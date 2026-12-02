package com.eried.eucplanet.ble

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.lang.reflect.Method

/**
 * Every kind of packet the app can send to an InMotion V12 HS, pinned.
 *
 * The app reads telemetry and changes a few wheel settings (horn, lights,
 * lock, speeds, volume). Some setting writes matter to the ride itself
 * (tiltback, lock), so this test lists every packet type the adapter can emit
 * and fails when one appears that nobody has reviewed. Ride-critical commands
 * the protocol code knows (pedal sensitivity, transport mode, calibration)
 * must never show up here without a deliberate change to this list.
 *
 * The adapter is driven through reflection over [WheelAdapter]: every method
 * that returns wheel bytes is called with a spread of arguments. A command
 * added to the interface later is therefore exercised automatically, and an
 * argument type this test does not know how to fill fails loudly instead of
 * being skipped.
 *
 * Service Mode diagnostic commands ([WheelAdapter.getDiagnosticCommands]) are
 * a separate, hidden surface and are not covered here.
 */
class WheelWriteAllowlistTest {

    /** Setting writes (CONTROL 0x60 subcommands) a V12 HS may receive. */
    private val v12ControlWrites = mapOf(
        "ext 60 21" to "tiltback speed (legacy short form, no alarm)",
        "ext 60 26" to "speaker volume",
        "ext 60 2d" to "daytime running light",
        "ext 60 31" to "lock / unlock",
        "ext 60 3e" to "alarm speed (V12 two-tier form)",
        "ext 60 50" to "headlight (V12 two-beam form)",
        "ext 60 51" to "horn (play sound)",
    )

    /** Queries and the connect handshake: they read, they do not change the wheel. */
    private val v12Reads = mapOf(
        "11 02" to "car type, serial number, firmware versions",
        "13 02" to "auth key request and echo (connect handshake)",
        "14 04" to "realtime telemetry",
        "14 10" to "unknown info block read at connect",
        "14 11" to "lifetime statistics",
        "14 20" to "current settings page",
        "16 02" to "per-pack BMS cell voltages",
    )

    /** Identified the way a real wheel does it: its carType reply (series 7, type 1 = id 71). */
    private fun v12Adapter() = InMotionV2Adapter().also { a ->
        val carType = InMotionV2Protocol.buildPacket(
            0x14, 0x82.toByte(), byteArrayOf(0x01, 0x01, 7, 1, 0, 0, 0)
        )
        a.onRawNotification(carType)
        assertEquals(InMotionV2Model.V12HS, a.detectedModel)
    }

    @Test
    fun v12EmitsOnlyReviewedPacketTypes() {
        val emitted = collectEmitted(v12Adapter())
        val expected = (v12ControlWrites.keys + v12Reads.keys).toSortedSet()
        val actual = emitted.keys.toSortedSet()

        val unreviewed = actual - expected
        assertTrue(
            "Unreviewed packet types for V12 HS. Review what they do to the wheel, then add them " +
                "to the allowlist:\n" + unreviewed.joinToString("\n") { "  $it  from ${emitted[it]}" } +
                "\n\nFull emitted set:\n" + describe(emitted),
            unreviewed.isEmpty()
        )
        // Keep the list honest: an entry nothing emits any more is stale.
        val stale = expected - actual
        assertTrue(
            "Allowlist entries the V12 HS adapter no longer emits, remove them:\n" +
                stale.joinToString("\n") { "  $it" } + "\n\nFull emitted set:\n" + describe(emitted),
            stale.isEmpty()
        )
    }

    @Test
    fun rideCriticalSettingsAreNotReachable() {
        // Pedal tilt 0x22, pedal sensitivity, transport mode 0x32, calibration 0x52.
        val forbidden = listOf("ext 60 22", "ext 60 25", "ext 60 32", "ext 60 52", "14 60 52")
        val emitted = collectEmitted(v12Adapter()).keys
        assertEquals(emptyList<String>(), forbidden.filter { it in emitted })
    }

    @Test
    fun v12ControlFramesUseTheV12Forms() {
        val a = v12Adapter()
        // Two-beam light: [0x50, low, high], not the V14 single byte.
        assertEquals(listOf(0x50, 1, 1), controlBody(a.setLight(true)))
        // Short tiltback form, no alarm bytes: 30.00 km/h = 3000 = 0x0BB8 LE.
        assertEquals(listOf(0x21, 0xB8, 0x0B), controlBody(a.setMaxSpeed(30f, 25f)))
        // Lock carries a single on/off byte.
        assertEquals(listOf(0x31, 1), controlBody(a.setLock(true)))
        assertEquals(listOf(0x31, 0), controlBody(a.setLock(false)))
    }

    // --- helpers ---

    /** Calls every byte-returning [WheelAdapter] method and keys each packet by type. */
    private fun collectEmitted(adapter: WheelAdapter): Map<String, String> {
        val seen = sortedMapOf<String, String>()
        for (m in byteMethods()) {
            for (args in argumentSets(m)) {
                // Some polls rotate (BMS packs), so call each a few times.
                repeat(4) {
                    val result = m.invoke(adapter, *args)
                    for (frame in frames(result)) {
                        seen.putIfAbsent(keyOf(frame), m.name)
                    }
                }
            }
        }
        return seen
    }

    private fun byteMethods(): List<Method> =
        WheelAdapter::class.java.methods
            // Kotlin adds static synthetic bridges (access$...$jd) for default methods.
            .filter { m -> !m.isSynthetic && !java.lang.reflect.Modifier.isStatic(m.modifiers) }
            .filter { m ->
                val r = m.genericReturnType.typeName
                r == "byte[]" || r == "java.util.List<byte[]>"
            }
            .sortedBy { it.name }

    private fun argumentSets(m: Method): List<Array<Any>> {
        val choices: List<List<Any>> = m.parameterTypes.map { t ->
            when (t) {
                java.lang.Boolean.TYPE -> listOf(true, false)
                java.lang.Float.TYPE -> listOf(0f, 20f, 45f)
                Integer.TYPE -> listOf(0, 1, 5, 9, 50, 100)
                ByteArray::class.java -> listOf(ByteArray(16) { it.toByte() })
                else -> throw AssertionError(
                    "WheelAdapter.${m.name} takes a ${t.name}; teach WheelWriteAllowlistTest to fill it"
                )
            }
        }
        return choices.fold(listOf(emptyList<Any>())) { acc, options ->
            acc.flatMap { prefix -> options.map { prefix + it } }
        }.map { it.toTypedArray() }
    }

    private fun frames(result: Any?): List<ByteArray> = when (result) {
        null -> emptyList()
        is ByteArray -> listOf(result)
        is List<*> -> result.filterIsInstance<ByteArray>()
        else -> throw AssertionError("Unexpected return ${result::class.java}")
    }

    /**
     * Packet type: `ext <cmd> [sub]` for the extended form (flags 0x16 with
     * routing 02 21), otherwise `<flags> <cmd> [sub]`. The sub byte is kept
     * only for CONTROL (0x60), the one command whose sub byte picks a setting.
     */
    private fun keyOf(frame: ByteArray): String {
        val p = InMotionV2Protocol.parsePacket(frame)
        assertNotNull("Not a valid InMotion V2 frame: ${hex(frame)}", p)
        p!!
        val d = p.data
        val extended = p.flags == InMotionV2Protocol.Flags.EXTENDED &&
            p.command == 0x02.toByte() && d.isNotEmpty() && d[0] == 0x21.toByte()
        return if (extended) {
            val cmd = d[1]
            if (cmd == InMotionV2Protocol.Command.CONTROL) "ext 60 %02x".format(d[2])
            else "ext %02x".format(cmd)
        } else {
            if (p.command == InMotionV2Protocol.Command.CONTROL) "%02x 60 %02x".format(p.flags, d[0])
            else "%02x %02x".format(p.flags, p.command)
        }
    }

    /** CONTROL sub-command and its arguments from an extended frame, as unsigned ints. */
    private fun controlBody(frame: ByteArray?): List<Int> {
        val p = InMotionV2Protocol.parsePacket(frame!!)!!
        // data = [0x21 routing, 0x60 CONTROL, sub, args...]
        assertEquals(InMotionV2Protocol.Command.CONTROL, p.data[1])
        return p.data.drop(2).map { it.toInt() and 0xFF }
    }

    private fun describe(m: Map<String, String>) =
        m.entries.joinToString("\n") { "  ${it.key}  from ${it.value}" }

    private fun hex(b: ByteArray) = b.joinToString(" ") { "%02x".format(it) }
}
