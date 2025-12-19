#!/usr/bin/env python3
# -- coding: utf-8 --
"""
server.py - ESP32 -> MQTT -> Flask -> Firebase backend
(Version 2.2: Stateful, App-Compatible)
"""
import os
import json
import signal
import sys
import time
import threading
from datetime import datetime
from pathlib import Path

import paho.mqtt.client as mqtt
from flask import Flask, request, jsonify
from flask_cors import CORS

MQTT_BROKER = "localhost"
MQTT_PORT = 1883
MQTT_TOPIC = "lora/data"
CONSTANT_TEMP = 38.5
ALERT_DISTANCE = 3.0

HISTORY_FILE = "history.json"
HISTORY_MAX_ENTRIES = 1000
SAVE_INTERVAL = 30

data_lock = threading.Lock()
token_lock = threading.Lock()

device_fcm_token = None
all_cattle_data = {}
history_data = {}
last_save_time = 0

try:
    import firebase_admin
    from firebase_admin import credentials, messaging
    FIREBASE_AVAILABLE = True
except Exception:
    FIREBASE_AVAILABLE = False

if FIREBASE_AVAILABLE:
    try:
        if Path("service-account-key.json").exists():
            cred = credentials.Certificate("service-account-key.json")
            firebase_admin.initialize_app(cred)
            print("Firebase Admin SDK initialized.")
        else:
            print("service-account-key.json not found. Firebase disabled.")
            FIREBASE_AVAILABLE = False
    except Exception as e:
        print(f"Firebase init error: {e}")
        FIREBASE_AVAILABLE = False
else:
    print("Firebase not available; push alerts disabled.")

def load_history_from_disk():
    global history_data, all_cattle_data
    if not os.path.exists(HISTORY_FILE):
        return
    try:
        with open(HISTORY_FILE, "r", encoding="utf-8") as f:
            data = json.load(f)
        if isinstance(data, dict):
            with data_lock:
                history_data = data
                for dev_id, entries in data.items():
                    if entries:
                        last = entries[-1]
                        all_cattle_data[dev_id] = {
                            "id": dev_id,
                            "distance": last.get("distance"),
                            "temperature": last.get("temperature", CONSTANT_TEMP),
                            "last_updated": last.get("timestamp"),
                            "alert_state": "IN_RANGE"
                        }
        print(f"Loaded history from {HISTORY_FILE}")
    except Exception as e:
        print(f"Error loading history: {e}")

def save_history_to_disk():
    tmp_path = HISTORY_FILE + ".tmp"
    try:
        with data_lock:
            to_write = {k: v[-HISTORY_MAX_ENTRIES:] for k, v in history_data.items()}
        with open(tmp_path, "w", encoding="utf-8") as f:
            json.dump(to_write, f, indent=2)
        os.replace(tmp_path, HISTORY_FILE)
    except Exception as e:
        print(f"Error saving history: {e}")

def maybe_save_history():
    global last_save_time
    now = time.time()
    if now - last_save_time > SAVE_INTERVAL:
        save_history_to_disk()
        last_save_time = now

load_history_from_disk()

def send_alert_to_phone(device_id, distance):
    global device_fcm_token
    with token_lock:
        token = device_fcm_token
    if not token:
        print("   -> No FCM token registered; skipping push.")
        return
    if not FIREBASE_AVAILABLE:
        print("   -> Firebase unavailable; skipping push.")
        return

    print(f"   -> Sending FCM alert for {device_id}...")
    message = messaging.Message(
        data={
            "title": "Cattle Alert!",
            "body": f"Cow {device_id} is out of range! (Distance: {distance:.2f} m)"
        },
        token=token
    )
    try:
        resp = messaging.send(message)
        print(f"   -> FCM push sent (msg id: {resp})")
    except Exception as e:
        print(f"   -> FCM send error: {e}")

def on_connect(client, userdata, flags, rc):
    print(f"MQTT connected (rc={rc})")
    client.subscribe(MQTT_TOPIC)
    print(f"   Subscribed to topic: {MQTT_TOPIC}")

def on_message(client, userdata, msg):
    global all_cattle_data, history_data
    
    try:
        payload = msg.payload.decode()
        print(f"[debug] MQTT Received: {payload}")
        data = json.loads(payload)
        
        cow_id = data.get("id")
        distance = data.get("distance")

        if not cow_id or distance is None:
            print("[warn] Ignoring message: 'id' or 'distance' missing.")
            return
        try:
            distance = float(distance)
        except Exception:
            print(f"[warn] distance is not numeric: {distance}")
            return
    except Exception as e:
        print(f"[warn] Payload/JSON decode error: {e}")
        return

    timestamp = datetime.now().strftime("%H:%M:%S")

    with data_lock:
        if cow_id not in all_cattle_data:
            all_cattle_data[cow_id] = {"id": cow_id, "alert_state": "IN_RANGE"}

        current_state = all_cattle_data[cow_id].get("alert_state", "IN_RANGE")

        all_cattle_data[cow_id]["distance"] = distance
        all_cattle_data[cow_id]["temperature"] = CONSTANT_TEMP
        all_cattle_data[cow_id]["last_updated"] = timestamp

        history_data.setdefault(cow_id, []).append({
            "timestamp": timestamp,
            "distance": distance,
            "temperature": CONSTANT_TEMP
        })
        if len(history_data[cow_id]) > HISTORY_MAX_ENTRIES:
            history_data[cow_id] = history_data[cow_id][-HISTORY_MAX_ENTRIES:]

        if distance > ALERT_DISTANCE and current_state == "IN_RANGE":
            print(f"ALERT: {cow_id} has gone OUT of range ({distance}m)!")
            threading.Thread(
                target=send_alert_to_phone,
                args=(cow_id, distance),
                daemon=True
            ).start()
            all_cattle_data[cow_id]["alert_state"] = "OUT_OF_RANGE"

        elif distance <= ALERT_DISTANCE and current_state == "OUT_OF_RANGE":
            print(f"OK: {cow_id} has returned to range ({distance}m).")
            all_cattle_data[cow_id]["alert_state"] = "IN_RANGE"

    maybe_save_history()

app = Flask(__name__)
CORS(app)

@app.route("/api/register-token", methods=["POST"])
def register_token():
    global device_fcm_token
    data = request.get_json(force=True, silent=True) or {}
    token = data.get("token")
    if not token:
        return jsonify({"status": "error", "message": "No token provided"}), 400
    with token_lock:
        device_fcm_token = token
    print("Registered FCM device token.")
    return jsonify({"status": "success"}), 200

@app.route("/api/cattle", methods=["GET"])
def get_all_cattle():
    print("-> Request received for /api/cattle")
    with data_lock:
        return jsonify(list(all_cattle_data.values()))

@app.route("/api/cattle/<device_id>", methods=["GET"])
def get_cattle_history(device_id):
    print(f"-> Request received for /api/cattle/{device_id}")
    with data_lock:
        if device_id not in history_data:
            return jsonify([]), 404
        return jsonify(list(history_data[device_id]))

mqtt_client = mqtt.Client()
mqtt_client.on_connect = on_connect
mqtt_client.on_message = on_message

def handle_exit(sig, frame):
    print("\nGraceful shutdown...")
    mqtt_client.loop_stop()
    mqtt_client.disconnect()
    save_history_to_disk()
    print("Shutdown complete.")
    sys.exit(0)

def main():
    signal.signal(signal.SIGINT, handle_exit)
    signal.signal(signal.SIGTERM, handle_exit)

    try:
        global mqtt_client
        mqtt_client = mqtt.Client(mqtt.CallbackAPIVersion.VERSION1)
        mqtt_client.on_connect = on_connect
        mqtt_client.on_message = on_message
        mqtt_client.connect(MQTT_BROKER, MQTT_PORT, keepalive=60)
        mqtt_client.loop_start()
        print("MQTT client started (background thread).")
    except Exception as e:
        print(f"MQTT connection error: {e}")
        return

    print(f"Flask API running on http://0.0.0.0:5000 (PID: {os.getpid()})")
    app.run(host="0.0.0.0", port=5000, debug=False, use_reloader=False)

if __name__ == "__main__":
    main()