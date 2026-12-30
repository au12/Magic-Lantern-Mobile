package com.au12.mlm

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import android.os.SystemClock
import android.os.storage.StorageManager
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.au12.mlm.core.Pipe

/** The cable, on Android. The interface is taken away from Android's own driver, so that it leaves the card alone. */
class AndroidPipe private constructor(
    val device: UsbDevice,
    private val manager: UsbManager,
    @Volatile private var connection: UsbDeviceConnection,
    private val face: UsbInterface,
    private val sender: UsbEndpoint,
    private val receiver: UsbEndpoint,
) : Pipe {
    @Volatile override var alive = true

    @Volatile override var patience = 5000

    /** Android says -1 for a refusal and for an answer that never came. The clock tells them apart. */
    private fun move(end: UsbEndpoint, b: ByteArray, at: Int, n: Int): Int {
        if (!alive) return -1
        val t = SystemClock.elapsedRealtime()
        val k = connection.bulkTransfer(end, b, at, minOf(n, PIECE), patience)
        return if (k < 0 && SystemClock.elapsedRealtime() - t > patience * 9 / 10) Pipe.LATE else k
    }
    override fun send(b: ByteArray, at: Int, n: Int) = move(sender, b, at, n)
    override fun receive(b: ByteArray, at: Int, n: Int) = move(receiver, b, at, n)
    override fun clearSend() { connection.controlTransfer(0x02, 1, 0, sender.address, null, 0, 1000) }
    override fun clearReceive() { connection.controlTransfer(0x02, 1, 0, receiver.address, null, 0, 1000) }
    override fun reset() { connection.controlTransfer(0x21, 0xFF, 0, face.id, null, 0, 2000); Thread.sleep(100) }
    /**
     * Clearing a halt by hand tells only the reader to count from the beginning, and the phone goes on where it was: each
     * then takes the other's packets for old ones. Choosing the interface once more is Android's only way to have both start anew.
     */
    override fun settle() { connection.setInterface(face) }

    override fun again(): Boolean {
        if (!alive) return false
        val old = connection
        try {
            old.releaseInterface(face)
            val c = manager.openDevice(device)
            if (c != null && c.claimInterface(face, true)) { connection = c; old.close(); return true }
            c?.close()
        } catch (_: RuntimeException) {} // it was pulled just now
        old.claimInterface(face, true)
        return false
    }

    override fun slots(): Int { val b = ByteArray(1); return if (connection.controlTransfer(0xA1, 0xFE, 0, face.id, b, 1, 1000) == 1) b[0].toInt() else 0 }

    fun close() {
        alive = false
        try { connection.releaseInterface(face); connection.close() } catch (_: RuntimeException) {}
    }

    companion object {
        /** What older Androids move in one go. */
        private const val PIECE = 16384

        private fun disk(d: UsbDevice): UsbInterface? = (0 until d.interfaceCount).map { d.getInterface(it) }
            .firstOrNull { it.interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE && it.interfaceSubclass == 6 && it.interfaceProtocol == 0x50 }

        fun isReader(d: UsbDevice) = disk(d) != null

        fun open(m: UsbManager, d: UsbDevice): AndroidPipe? {
            val face = disk(d) ?: return null
            val ends = (0 until face.endpointCount).map { face.getEndpoint(it) }.filter { it.type == UsbConstants.USB_ENDPOINT_XFER_BULK }
            val out = ends.firstOrNull { it.direction == UsbConstants.USB_DIR_OUT } ?: return null
            val back = ends.firstOrNull { it.direction == UsbConstants.USB_DIR_IN } ?: return null
            val c = m.openDevice(d) ?: return null
            if (!c.claimInterface(face, true)) { c.close(); return null }
            if (face.alternateSetting != 0) c.setInterface(face)
            return AndroidPipe(d, m, c, face, out, back)
        }
    }
}

/** A reader in the phone's socket. */
class Port(val id: String, val about: String, val device: UsbDevice?)

/** The phone's sockets. A test puts others in its place. */
interface Ports {
    val possible: Boolean
    /** Told of every reader that comes (true), goes (false), and of each answer to [ask]. */
    fun listen(changed: (Port, Boolean) -> Unit, answered: (Port) -> Unit)
    fun find(): Port?
    fun allowed(p: Port): Boolean
    fun ask(p: Port)
    fun open(p: Port): Pipe?
    fun close(p: Pipe) {}
    /** Memory cards and USB disks that Android has open itself, as far as it says. */
    fun mounted(): List<String> = emptyList()
}

/** Notices readers that come and go, and asks for them. */
class Readers(private val context: Context) : Ports {
    private val manager = context.getSystemService(Context.USB_SERVICE) as UsbManager?
    private val action = context.packageName + ".READER"

    override fun listen(changed: (Port, Boolean) -> Unit, answered: (Port) -> Unit) {
        val events = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val d = IntentCompat.getParcelableExtra(i, UsbManager.EXTRA_DEVICE, UsbDevice::class.java) ?: return
                when (i.action) {
                    UsbManager.ACTION_USB_DEVICE_DETACHED -> changed(port(d), false)
                    UsbManager.ACTION_USB_DEVICE_ATTACHED -> if (AndroidPipe.isReader(d)) changed(port(d), true)
                    action -> answered(port(d))
                }
            }
        }
        ContextCompat.registerReceiver(context, events, IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED); addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
        }, ContextCompat.RECEIVER_EXPORTED)
        ContextCompat.registerReceiver(context, events, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
    }

    override val possible get() = manager != null && context.packageManager.hasSystemFeature("android.hardware.usb.host")
    override fun find() = manager?.deviceList?.values?.firstOrNull { AndroidPipe.isReader(it) }?.let { port(it) }
    override fun allowed(p: Port) = p.device != null && manager?.hasPermission(p.device) == true
    override fun ask(p: Port) {
        val i = PendingIntent.getBroadcast(context, 0, Intent(action).setPackage(context.packageName), PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        manager?.requestPermission(p.device, i)
    }
    override fun open(p: Port): Pipe? = manager?.let { AndroidPipe.open(it, p.device ?: return null) }
    override fun close(p: Pipe) { (p as? AndroidPipe)?.close() }
    override fun mounted(): List<String> = try {
        context.getSystemService(StorageManager::class.java).storageVolumes.filter { it.isRemovable }.map { it.state }
    } catch (_: RuntimeException) { emptyList() }

    companion object { fun port(d: UsbDevice) = Port(d.deviceName, "vendor %04x product %04x".format(d.vendorId, d.productId), d) }
}
