package com.eried.eucplanet.ble.virtual

import com.eried.eucplanet.ble.InMotionV2Protocol
import com.eried.eucplanet.ble.InMotionV2Protocol.Command
import com.eried.eucplanet.util.ByteUtils
import kotlin.math.abs

/**
 * Software fake of an InMotion V12 HS (model id 71: series 7, type 1).
 *
 * Built from the V12 layouts the app already parses ([com.eried.eucplanet.ble.InMotionV2ParserV12])
 * and the V12 command forms ([com.eried.eucplanet.ble.InMotionV2LegacyCommands]), not from a
 * capture. When a real V12 HS capture arrives, its frames should replace the
 * builders here so the simulator stops agreeing with the parser by construction.
 *
 * Behaviour:
 * - Answers carType, serial, versions, settings, lifetime stats and realtime
 *   polls with V12-shaped frames.
 * - Runs the auth echo (the app asks for it before a lock).
 * - Applies the V12 control writes: two-beam light, short tiltback, two-tier
 *   alarm, lock, volume. The next settings or realtime poll reports the change,
 *   the same loop a real wheel uses.
 * - Speed follows [speedProfile]; a locked wheel reads 0 and pcMode 0.
 * - [poweredOn] = false makes it silent, like a wheel that was switched off.
 *
 * [clockMs] is injectable so JVM tests can drive time.
 */
class V12HSVirtualWheel(
    private val clockMs: () -> Long = System::currentTimeMillis,
    private val speedProfile: (elapsedMs: Long) -> Float = ::defaultRide,
) : VirtualWheel {

    override val displayName = "Virtual InMotion V12 HS"
    override val id = "V12HS"
    /** Same shape as a real V12 HS advert, so name routing is exercised too. */
    override val bleName = "V12HS-VIRTUAL"

    companion object {
        const val SERIES: Byte = 7
        const val TYPE: Byte = 1
        const val START_BATTERY_PCT = 90f
        /** Fixed "encrypted" key handed out by the auth step. */
        val AUTH_KEY = ByteArray(16) { (0xA0 + it).toByte() }

        /** Parked for 5 s, then a gentle ride swinging 0..30 km/h over a minute. */
        fun defaultRide(elapsedMs: Long): Float {
            if (elapsedMs < 5_000) return 0f
            val t = (elapsedMs - 5_000) / 60_000.0 * 2 * Math.PI
            return (15.0 - 15.0 * kotlin.math.cos(t)).toFloat()
        }
    }

    /** False = switched off: no replies at all. */
    @Volatile override var poweredOn = true

    override fun setPower(on: Boolean): Boolean { poweredOn = on; return true }

    var locked = false; private set
    var lowBeam = false; private set
    var highBeam = false; private set
    var tiltbackKmh = 50f; private set
    var alarm1Kmh = 45f; private set
    var alarm2Kmh = 48f; private set
    var volume = 60; private set
    var hornCount = 0; private set

    private var startMs = clockMs()
    private var lastFrameMs = 0L
    private var tripMeters = 0.0
    private var batteryPct = START_BATTERY_PCT

    override fun reset() {
        locked = false
        lowBeam = false
        highBeam = false
        tiltbackKmh = 50f
        alarm1Kmh = 45f
        alarm2Kmh = 48f
        volume = 60
        hornCount = 0
        startMs = clockMs()
        lastFrameMs = 0L
        tripMeters = 0.0
        batteryPct = START_BATTERY_PCT
    }

    override fun onWrite(data: ByteArray): List<ByteArray> {
        if (!poweredOn) return emptyList()
        val p = InMotionV2Protocol.parsePacket(data) ?: return emptyList()
        val d = p.data
        val cmd = p.command.toInt() and 0xFF

        // Extended routing: data = [0x21, cmd, args...]
        if (p.flags == InMotionV2Protocol.Flags.EXTENDED && cmd == 0x02 &&
            d.size >= 2 && d[0] == 0x21.toByte()
        ) {
            return if (d[1] == Command.CONTROL) handleControl(d.copyOfRange(2, d.size)) else emptyList()
        }

        // Auth: requestAuthKey = 13 02 [00 00 02], verifyAuth = 13 02 [00 00 82 key...]
        if (p.flags == 0x13.toByte() && cmd == 0x02 && d.size >= 3) {
            return when (d[2].toInt() and 0xFF) {
                0x02 -> listOf(packet(0x13, 0x02, byteArrayOf(0x80.toByte(), 0x02) + AUTH_KEY))
                0x82 -> {
                    val ok = d.size >= 19 && d.copyOfRange(3, 19).contentEquals(AUTH_KEY)
                    listOf(packet(0x13, 0x02, byteArrayOf(0x80.toByte(), 0x82.toByte(), (if (ok) 1 else 0).toByte())))
                }
                else -> emptyList()
            }
        }

        val sub = d.firstOrNull()?.toInt()?.and(0xFF)
        return when (cmd) {
            0x02 -> when (sub) {
                0x01 -> listOf(carType())
                0x02 -> listOf(serial())
                0x06 -> listOf(versions())
                else -> emptyList()
            }
            0x04 -> listOf(telemetry())
            0x11 -> listOf(totalStats())
            0x20 -> listOf(settings())
            0x60 -> handleControl(d)
            else -> emptyList()   // 0x10 "useless data" and anything unknown
        }
    }

    /** [body] = [sub, args...] of a CONTROL write. Real wheels send no reply the app needs. */
    private fun handleControl(body: ByteArray): List<ByteArray> {
        if (body.isEmpty()) return emptyList()
        fun u16(off: Int) = ByteUtils.getUint16LE(body, off) / 100f
        when (body[0].toInt() and 0xFF) {
            0x21 -> if (body.size >= 3) tiltbackKmh = u16(1)
            0x3e -> if (body.size >= 5) { alarm1Kmh = u16(1); alarm2Kmh = u16(3) }
            0x31 -> if (body.size >= 2) locked = body[1].toInt() == 1
            0x50 -> if (body.size >= 3) { lowBeam = body[1].toInt() == 1; highBeam = body[2].toInt() == 1 }
            0x26 -> if (body.size >= 2) volume = body[1].toInt() and 0xFF
            0x51 -> hornCount++
        }
        return emptyList()
    }

    // --- frames ---

    private fun packet(flags: Int, cmd: Int, data: ByteArray) =
        InMotionV2Protocol.buildPacket(flags.toByte(), cmd.toByte(), data)

    private fun carType() =
        packet(0x14, 0x02, byteArrayOf(0x01, 0x01, SERIES, TYPE, 0, 0, 0, 0, 0))

    private fun serial(): ByteArray =
        packet(0x14, 0x02, byteArrayOf(0x02) + "V12HSVIRTUAL0001".toByteArray(Charsets.US_ASCII))

    /** Driver 1.4.7, Main 2.0.15, BLE 1.1.3 at the offsets parseVersions reads. */
    private fun versions(): ByteArray {
        val d = ByteArray(24)
        d[0] = 0x06
        fun ver(off: Int, major: Int, minor: Int, patch: Int) {
            d[1 + off] = (patch and 0xFF).toByte(); d[2 + off] = (patch shr 8).toByte()
            d[3 + off] = minor.toByte(); d[4 + off] = major.toByte()
        }
        ver(1, 1, 4, 7)
        ver(10, 2, 0, 15)
        ver(19, 1, 1, 3)
        return packet(0x14, 0x02, d)
    }

    /** V12 settings page; byte 0 is the 0x20 echo, offsets as in parseSettings. */
    private fun settings(): ByteArray {
        val d = ByteArray(44)
        d[0] = 0x20
        put16(d, 9, (tiltbackKmh * 100).toInt())
        put16(d, 11, (alarm1Kmh * 100).toInt())
        put16(d, 13, (alarm2Kmh * 100).toInt())
        put16(d, 17, 600)                 // standby 10 min
        d[22] = volume.toByte()
        d[39] = 0x01                      // sound on
        return packet(0x14, 0x20, d)
    }

    private fun totalStats(): ByteArray {
        val d = ByteArray(20)
        put32(d, 0, 321_000)              // 3210.00 km in 10 m units
        put32(d, 12, 150 * 3600)
        put32(d, 16, 300 * 3600)
        return packet(0x14, 0x11, d)
    }

    /** V12 realtime layout, see InMotionV2ParserV12.parseTelemetry. */
    private fun telemetry(): ByteArray {
        val now = clockMs()
        val dtSec = if (lastFrameMs == 0L) 0f else ((now - lastFrameMs) / 1000f).coerceIn(0f, 2f)
        lastFrameMs = now

        val speed = if (locked) 0f else speedProfile(now - startMs).coerceIn(-70f, 70f)
        tripMeters += abs(speed) / 3.6 * dtSec
        val current = if (abs(speed) > 0.5f) 4f + abs(speed) * 0.4f else 0.2f
        batteryPct = (batteryPct - current * dtSec / 3600f).coerceAtLeast(0f)
        val voltage = 68f + batteryPct / 100f * 16f       // 20S: 68 V empty, 84 V full
        val power = voltage * current
        val pwm = if (abs(speed) > 0.5f) (10f + abs(speed) * 0.9f).coerceAtMost(95f) else 0f

        val d = ByteArray(60)
        put16(d, 0, (voltage * 100).toInt())
        put16(d, 2, (current * 100).toInt())
        put16(d, 4, (speed * 100).toInt())
        put16(d, 6, 0)                                   // torque
        put16(d, 8, (pwm * 100).toInt())
        put16(d, 10, (power / 100).toInt())              // batPower, parser scales ×100
        put16(d, 12, power.toInt())                      // motPower
        put16(d, 22, (tripMeters / 10).toInt())          // 0.01 km
        put16(d, 24, (batteryPct * 100).toInt())
        put16(d, 28, 18000)
        put16(d, 30, (tiltbackKmh * 100).toInt())
        put16(d, 32, 6000)
        // MOS 40 C, MOT 38 C, BAT 0, BOARD 35 C, CPU 42 C, IMU 33 C (raw = C + 176)
        intArrayOf(40, 38, -176, 35, 42, 33).forEachIndexed { i, c -> d[40 + i] = (c + 176).toByte() }
        val pcMode = if (locked) 0 else 1
        val motorActive = if (abs(speed) > 0.5f) 0x40 else 0
        d[54] = (pcMode or motorActive).toByte()
        d[55] = ((if (lowBeam) 1 else 0) or (if (highBeam) 2 else 0)).toByte()
        return packet(0x14, 0x04, d)
    }

    private fun put16(t: ByteArray, off: Int, v: Int) {
        t[off] = (v and 0xFF).toByte(); t[off + 1] = ((v shr 8) and 0xFF).toByte()
    }

    private fun put32(t: ByteArray, off: Int, v: Int) {
        for (i in 0..3) t[off + i] = ((v shr (8 * i)) and 0xFF).toByte()
    }
}
