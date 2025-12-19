# Cattler: Intelligent Edge-IoT Cattle Monitoring System

**Cattler** is an end-to-end IoT solution designed to solve the problem of livestock loss and health monitoring in grazing fields. It utilizes **LoRa (Long Range)** communication for off-grid tracking and an **Edge Computing** architecture to process data locally using a **Monte Carlo Localization Filter**.

---

## Key Features

* **Real-Time Tracking:** Sub-second updates of cattle distance using LoRa RSSI.
* **Monte Carlo Localization:** A probabilistic particle filter implemented on the Edge Server to smooth noisy RSSI signals and improve distance accuracy.
* **Edge Computing:** Runs entirely on a local Raspberry Pi network, functioning perfectly without internet access.
* **Live Dashboard:** Native Android App featuring sliding graphs for distance and temperature visualization.
* **Proactive Alerts:** Firebase Push Notifications trigger immediately when cattle breach the 100m geofence.

---

## Tech Stack

### Hardware Layer

* **Sender Node (Collar):** ESP32 + LoRa SX1278 (Broadcasts ID & Vital Stats).
* **Gateway Node:** ESP32 + LoRa SX1278 (Receives packets, measures RSSI, forwards to Server via WiFi).
* **Edge Server:** Raspberry Pi 4 (Hosts MQTT Broker & Python Backend).

### Software Layer

* **Mobile App:** Kotlin (Android), MPAndroidChart, Retrofit, ViewBinding.
* **Backend:** Python, Flask, Paho-MQTT.
* **Communication:** MQTT (Live Data), REST API (Historical Data), LoRa (Node-to-Gateway).

---

## System Architecture

**1. Sensing:** The Collar Node gathers temperature and broadcasts beacon packets.

**2. Aggregation:** The Gateway receives packets, calculates RSSI, and publishes JSON to the MQTT Broker.

**3. Processing:** The Raspberry Pi runs the **Monte Carlo Filter** to estimate true distance from noisy RSSI data.

**4. Visualization:** The Android App subscribes to the processed data topic for live visualization.

---

## Setup & Installation

### 1. Hardware Setup

1. Connect **LoRa SX1278** modules to both ESP32 boards (SPI connection).
2. Flash `collar_node.ino` to the Sender ESP32.
3. Flash `gateway_node.ino` to the Receiver ESP32 (Ensure WiFi credentials are updated).

### 2. Edge Server (Raspberry Pi)

1. Install Mosquitto Broker: `sudo apt install mosquitto`.
2. Install Python dependencies:
   ```bash
   pip install -r server/requirements.txt
   ```
3. Start the server:
   ```bash
   python3 server/server.py
   ```

### 3. Android App

1. Open the `android-app` folder in **Android Studio**.
2. Sync Gradle files.
3. Update the `serverIp` in `RetrofitInstance.kt` and `MqttClientHelper.kt` to match your Raspberry Pi's IP address.
4. Build and Run on an Android Device (Target SDK 32+ recommended).

---

## The Monte Carlo Algorithm

To handle the high variance in LoRa signal strength (RSSI), we implemented a customized Particle Filter.

1. **Initialize:** Generate N random particles representing possible distances.
2. **Predict:** Move particles based on estimated cow movement speed.
3. **Update:** Assign weights to particles based on how closely they match the actual RSSI reading.
4. **Resample:** Select the most probable particles to form the new estimated distance.

---

## Contributors

* **Contributor Name** - Group-27

---

*Academic Project 2025*