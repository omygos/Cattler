def on_message(client, userdata, msg):
    global all_cattle_data, history_data

    try:
        payload = msg.payload.decode()
        print(f"MQTT Received: {payload}")
        data = json.loads(payload)

        cow_id = data.get("id")
        distance = data.get("distance")

        if not cow_id:
            print("Ignoring message: No id found.")
            return

        with data_lock:
            timestamp = datetime.now().strftime("%H:%M:%S")

            if cow_id not in all_cattle_data:
                all_cattle_data[cow_id] = {"id": cow_id}

            if distance is not None:
                all_cattle_data[cow_id]["distance"] = distance

            all_cattle_data[cow_id]["temperature"] = CONSTANT_TEMP

            if cow_id not in history_data:
                history_data[cow_id] = []

            history_data[cow_id].append({
                "timestamp": timestamp,
                "temperature": CONSTANT_TEMP,
                "distance": distance
            })

            if len(history_data[cow_id]) > 100:
                history_data[cow_id] = history_data[cow_id][-100:]

        if distance is not None and distance > ALERT_DISTANCE:
            print(f"ALERT: {cow_id} is out of range ({distance}m).")
            send_alert_to_phone(cow_id, distance)

    except json.JSONDecodeError:
        print(f"Error decoding JSON: {msg.payload.decode()}")
    except Exception as e:
        print(f"Error in on_message: {e}")
