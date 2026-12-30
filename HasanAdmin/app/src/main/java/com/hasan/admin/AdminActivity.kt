package com.hasan.admin

import android.app.AlertDialog
import android.graphics.Color
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit

class AdminActivity : AppCompatActivity() {

    private lateinit var tvStats: TextView
    private lateinit var rvDevices: RecyclerView
    private val deviceList = mutableListOf<DeviceModel>()
    private lateinit var adapter: DeviceAdapter

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_admin)

        tvStats = findViewById(R.id.tvStats)
        rvDevices = findViewById(R.id.rvDevices)
        rvDevices.layoutManager = LinearLayoutManager(this)
        adapter = DeviceAdapter(deviceList) { device -> showControlDialog(device) }
        rvDevices.adapter = adapter

        findViewById<Button>(R.id.btnRefresh).setOnClickListener { loadDevices() }
        loadDevices()
    }

    private fun loadDevices() {
        tvStats.text = "লোড হচ্ছে..."
        lifecycleScope.launch {
            val list = withContext(Dispatchers.IO) {
                val result = mutableListOf<DeviceModel>()
                try {
                    val conn = (URL("${FirebaseConfig.DB_URL}/devices.json").openConnection() as HttpURLConnection)
                    val text = conn.inputStream.bufferedReader().readText().trim()
                    if (text != "null" && text.isNotEmpty()) {
                        val root = JSONObject(text)
                        val keys = root.keys()
                        while (keys.hasNext()) {
                            val id = keys.next()
                            val obj = root.getJSONObject(id)
                            result.add(
                                DeviceModel(
                                    deviceId = id,
                                    deviceName = obj.optString("deviceName", "Unknown Phone"),
                                    status = obj.optString("status", "pending"),
                                    expiryTime = obj.optLong("expiryTime", 0L)
                                )
                            )
                        }
                    }
                } catch (_: Exception) {}
                result
            }
            deviceList.clear()
            deviceList.addAll(list.sortedBy { it.status != "pending" })
            adapter.notifyDataSetChanged()
            val activeCount = list.count { it.status == "approved" }
            val pendingCount = list.count { it.status == "pending" }
            tvStats.text = "মোট ডিভাইস: ${list.size} | Active: $activeCount | Pending: $pendingCount\n(যেকোনো নামের উপর ট্যাপ করে কন্ট্রোল করুন)"
        }
    }

    private fun showControlDialog(device: DeviceModel) {
        val options = arrayOf(
            "Approve (Unlimited)",
            "Approve (1 Day)",
            "Approve (7 Days)",
            "Approve (30 Days)",
            "Approve (Custom Days...)",
            "Block / Stop App",
            "Delete Device"
        )
        AlertDialog.Builder(this)
            .setTitle(device.deviceName)
            .setItems(options) { _, which ->
                when (which) {
                    0 -> updateDevice(device.deviceId, "approved", -1L)
                    1 -> updateDevice(device.deviceId, "approved", daysFromNow(1))
                    2 -> updateDevice(device.deviceId, "approved", daysFromNow(7))
                    3 -> updateDevice(device.deviceId, "approved", daysFromNow(30))
                    4 -> askCustomDays(device)
                    5 -> updateDevice(device.deviceId, "blocked", 0L)
                    6 -> deleteDevice(device.deviceId)
                }
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun askCustomDays(device: DeviceModel) {
        val input = EditText(this).apply {
            hint = "কত দিন? (যেমন: 15)"
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
        }
        AlertDialog.Builder(this)
            .setTitle("Custom Days দিন")
            .setView(input)
            .setPositiveButton("Save") { _, _ ->
                val days = input.text.toString().toLongOrNull() ?: 1L
                updateDevice(device.deviceId, "approved", daysFromNow(days))
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    private fun daysFromNow(days: Long): Long =
        System.currentTimeMillis() + TimeUnit.DAYS.toMillis(days)

    private fun updateDevice(deviceId: String, status: String, expiryTime: Long) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val payload = JSONObject().apply {
                    put("status", status)
                    put("expiryTime", expiryTime)
                }
                val conn = (URL("${FirebaseConfig.DB_URL}/devices/$deviceId.json").openConnection() as HttpURLConnection).apply {
                    requestMethod = "PATCH"
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                }
                OutputStreamWriter(conn.outputStream).use { it.write(payload.toString()) }
                conn.responseCode
            } catch (_: Exception) {}
            withContext(Dispatchers.Main) { loadDevices() }
        }
    }

    private fun deleteDevice(deviceId: String) {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val conn = (URL("${FirebaseConfig.DB_URL}/devices/$deviceId.json").openConnection() as HttpURLConnection).apply {
                    requestMethod = "DELETE"
                }
                conn.responseCode
            } catch (_: Exception) {}
            withContext(Dispatchers.Main) { loadDevices() }
        }
    }

    class DeviceAdapter(
        private val items: List<DeviceModel>,
        private val onClick: (DeviceModel) -> Unit
    ) : RecyclerView.Adapter<DeviceAdapter.VH>() {

        class VH(v: View) : RecyclerView.ViewHolder(v) {
            val tvName: TextView = v.findViewById(R.id.tvName)
            val tvId: TextView = v.findViewById(R.id.tvDeviceId)
            val tvStatus: TextView = v.findViewById(R.id.tvStatusExpiry)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val v = LayoutInflater.from(parent.context).inflate(R.layout.item_device, parent, false)
            return VH(v)
        }

        override fun getItemCount() = items.size

        override fun onBindViewHolder(holder: VH, position: Int) {
            val d = items[position]
            holder.tvName.text = d.deviceName
            holder.tvId.text = "ID: ${d.deviceId}"

            val expiryText = when {
                d.status == "pending" -> "PENDING (অনুমতি বাকি)"
                d.status == "blocked" -> "BLOCKED (বন্ধ করা হয়েছে)"
                d.expiryTime == -1L -> "ACTIVE — Unlimited"
                else -> {
                    val leftMs = d.expiryTime - System.currentTimeMillis()
                    if (leftMs > 0) {
                        val daysLeft = TimeUnit.MILLISECONDS.toDays(leftMs) + 1
                        "ACTIVE — প্রায় $daysLeft দিন বাকি"
                    } else "EXPIRED (মেয়াদ শেষ)"
                }
            }
            holder.tvStatus.text = expiryText
            holder.tvStatus.setTextColor(
                when {
                    d.status == "approved" && (d.expiryTime == -1L || d.expiryTime > System.currentTimeMillis()) -> Color.parseColor("#00E676")
                    d.status == "pending" -> Color.parseColor("#FFEA00")
                    else -> Color.parseColor("#FF5252")
                }
            )
            holder.itemView.setOnClickListener { onClick(d) }
        }
    }
}
