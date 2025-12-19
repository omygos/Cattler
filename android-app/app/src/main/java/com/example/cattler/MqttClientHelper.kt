package com.example.cattler

import android.content.Context
import android.util.Log
import info.mqtt.android.service.MqttAndroidClient
import org.eclipse.paho.client.mqttv3.*

class MqttClientHelper(context: Context) {

    companion object {
        const val TAG = "MqttClientHelper"
    }

    private var client: MqttAndroidClient
    private val serverUri: String
    private val clientId: String

    init {
        // ✅ USING THE IP YOU JUST SHOWED ME
        val serverIp = "10.179.14.25"
        serverUri = "tcp://$serverIp:1883"
        clientId = MqttClient.generateClientId()
        client = MqttAndroidClient(context.applicationContext, serverUri, clientId)
    }

    fun connect(onSuccess: () -> Unit, onFailure: (Throwable) -> Unit) {
        try {
            if (client.isConnected) {
                onSuccess()
                return
            }
            val options = MqttConnectOptions()
            options.isAutomaticReconnect = true
            options.isCleanSession = true

            client.connect(options, null, object : IMqttActionListener {
                override fun onSuccess(asyncActionToken: IMqttToken?) {
                    Log.d(TAG, "✅ MQTT Connection SUCCESS")
                    onSuccess()
                }
                override fun onFailure(asyncActionToken: IMqttToken?, exception: Throwable?) {
                    Log.e(TAG, "❌ MQTT Connection FAILED: ${exception?.message}")
                    onFailure(exception ?: RuntimeException("Unknown"))
                }
            })
        } catch (e: MqttException) {
            Log.e(TAG, "Error connecting", e)
            onFailure(e)
        }
    }

    fun subscribe(topic: String, onMessage: (String) -> Unit) {
        try {
            client.subscribe(topic, 1, null, object : IMqttActionListener {
                override fun onSuccess(asyncActionToken: IMqttToken?) {
                    Log.d(TAG, "✅ Subscribed to $topic")
                }
                override fun onFailure(asyncActionToken: IMqttToken?, exception: Throwable?) {
                    Log.e(TAG, "❌ Failed to subscribe to $topic")
                }
            })

            client.setCallback(object : MqttCallbackExtended {
                override fun connectComplete(reconnect: Boolean, serverURI: String?) {}
                override fun connectionLost(cause: Throwable?) {}
                override fun deliveryComplete(token: IMqttDeliveryToken?) {}
                override fun messageArrived(topic: String?, message: MqttMessage?) {
                    if (message != null) onMessage(message.toString())
                }
            })
        } catch (e: MqttException) {
            Log.e(TAG, "Error subscribing", e)
        }
    }

    fun disconnect() {
        if (client.isConnected) client.disconnect()
    }
}