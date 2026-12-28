package io.github.andreiculeva.phonoscope

import io.github.andreiculeva.phonoscope.core.*
import io.github.andreiculeva.phonoscope.core.PowerMeter.Basis
import io.github.andreiculeva.phonoscope.probes.HeatProbe
import io.github.andreiculeva.phonoscope.probes.ThermalReport
import java.util.Locale
import kotlin.test.*

class PowerMeterTest {
    private fun input(now: Long = 0, raw: Int? = null, uah: Long? = null, level: Float = 60f, volts: Float = 4f, charging: Boolean = false, plugged: Boolean = charging, mah: Float = 5000f, toFull: Long? = null, toEmpty: Long? = null) =
        PowerMeter.Input(now, raw, uah, level, volts, charging, plugged, mah, toFull, toEmpty)

    @Test fun `microamps by the book`() {
        val o = PowerMeter().feed(input(raw = -500_000))
        assertEquals(-2f, o.watts, 0.001f); assertEquals(Basis.CURRENT, o.basis); assertEquals(PowerSource.MEASURED, o.source)
    }

    @Test fun `milliamps, as on many phones`() = assertEquals(-2f, PowerMeter().feed(input(raw = -500)).watts, 0.001f)

    @Test fun `positive while discharging is still discharging`() {
        val m = PowerMeter()
        assertEquals(-2f, m.feed(input(raw = 500_000)).watts, 0.001f)
        // The same phone on a charger turns the sign round
        assertEquals(8f, m.feed(input(raw = -2_000_000, charging = true)).watts, 0.001f)
    }

    @Test fun `a phone without a sign charges when it says it charges`() {
        val m = PowerMeter()
        m.feed(input(raw = 500_000))
        assertEquals(8f, m.feed(input(raw = 2_000_000, charging = true)).watts, 0.001f)
    }

    @Test fun `a weak charger can lose against the phone`() {
        val m = PowerMeter()
        m.feed(input(raw = -500_000)); m.feed(input(raw = 900_000, charging = true))
        assertEquals(-0.4f, m.feed(input(raw = -100_000, charging = true)).watts, 0.001f)
    }

    @Test fun `a trickle in microamps is not a flood in milliamps`() = assertTrue(PowerMeter().feed(input(raw = 9000, level = 100f, plugged = true)).watts < 0.1f)

    @Test fun `without a current the charge counter gives an estimate`() {
        val m = PowerMeter(); var o: PowerMeter.Output? = null
        // 1 mAh every 6 seconds is 600 mA
        for (k in 0..20) o = m.feed(input(now = k * 6000L, raw = Int.MIN_VALUE, uah = 3_000_000L - k * 1000L))
        assertEquals(Basis.COUNTER, o!!.basis); assertEquals(PowerSource.ESTIMATED, o.source); assertEquals(-2.4f, o.watts, 0.05f)
    }

    @Test fun `without a counter the percentage gives an estimate`() {
        val m = PowerMeter(); var o: PowerMeter.Output? = null
        // 1% of 5000 mAh a minute is 3000 mA
        for (s in 0..240) o = m.feed(input(now = s * 1000L, raw = 0, level = 40f + s / 60, charging = true))
        assertEquals(Basis.LEVEL, o!!.basis); assertEquals(12f, o.watts, 0.2f)
    }

    @Test fun `at first the prediction has to do`() {
        val o = PowerMeter().feed(input(raw = null, level = 50f, toEmpty = 5 * 3_600_000L))
        assertEquals(Basis.PREDICTION, o.basis); assertEquals(-2f, o.watts, 0.001f)
    }

    @Test fun `knowing nothing is said, not guessed`() { val o = PowerMeter().feed(input()); assertTrue(o.watts.isNaN()); assertEquals(PowerSource.NONE, o.source) }

    @Test fun `an estimate starts over when the cable goes in`() {
        val m = PowerMeter()
        for (k in 0..20) m.feed(input(now = k * 6000L, uah = 3_000_000L - k * 1000L))
        assertEquals(Basis.NONE, m.feed(input(now = 130_000, uah = 2_980_000, charging = true)).basis)
    }

    @Test fun `zero is right for a full phone and wrong for one on battery`() {
        val m = PowerMeter()
        m.feed(input(raw = -500_000))
        assertEquals(0f, m.feed(input(raw = 0, plugged = true, level = 100f)).watts)
        assertEquals(Basis.NONE, m.feed(input(raw = 0)).basis)
    }
}

class ThermalTest {
    @Test fun `units of the kernel`() {
        assertEquals(41.5f, HeatProbe.celsius("41500")); assertEquals(41.5f, HeatProbe.celsius("415")); assertEquals(41f, HeatProbe.celsius("41"))
        assertNull(HeatProbe.celsius("-273000")); assertNull(HeatProbe.celsius("0")); assertNull(HeatProbe.celsius(null)); assertNull(HeatProbe.celsius("x"))
    }

    @Test fun `sensor names find their part`() {
        for ((name, part) in mapOf("cpu-0-0-usr" to "CPU", "gpuss-0" to "GPU", "battery" to "BATTERY", "mtktsbattery" to "BATTERY", "quiet-therm-adc" to "SKIN", "VIRTUAL-SKIN" to "SKIN",
            "BIG" to "CPU", "G3D" to "GPU", "TPU" to "NPU", "mdmss-0" to "MODEM", "usbc-therm-adc" to "CHARGER", "cam-flash-therm-adc" to "CAMERA", "display-rx-ddic" to "DISPLAY", "zeroc-0-step" to "OTHER"))
            assertEquals(part, HeatProbe.partOf(name).name, name)
    }

    @Test fun `the thermal report`() {
        val r = ThermalReport.parse("""
            Thermal Status: 0
            Cached temperatures:
            	Temperature{mValue=30.0, mType=3, mName=skin, mStatus=0}
            Current temperatures from HAL:
            	Temperature{mValue=52.4, mType=0, mName=CPU0, mStatus=0}
            	Temperature{mValue=31.2, mType=3, mName=skin, mStatus=1}
            	Temperature{mValue=NaN, mType=1, mName=GPU, mStatus=0}
            	Temperature{mValue=3900.0, mType=6, mName=vbat, mStatus=0}
            Current cooling devices from HAL:
            	CoolingDevice{mValue=2, mType=2, mName=thermal-cpufreq-0}
            Temperature static thresholds from HAL:
            	TemperatureThreshold{mType=3, mName=skin, mHotThrottlingThresholds=[NaN, 39.0, 41.0, 43.0, 45.0, 47.0, 55.0], mColdThrottlingThresholds=[NaN, NaN, NaN, NaN, NaN, NaN, NaN]}
        """.trimIndent().lines())
        assertEquals(listOf("CPU0" to 52.4f, "skin" to 31.2f), r.temps.map { it.name to it.celsius })
        assertEquals(1, r.temps[1].status); assertEquals(listOf("thermal-cpufreq-0" to 2), r.cooling); assertEquals(43f, r.limits["skin"])
    }
}

class UnitsTest {
    @BeforeTest fun english() { Locale.setDefault(Locale.US); Units.fahrenheit = false }

    @Test fun numbers() {
        assertEquals("31.4 °C", Units.temp(31.4f)); assertEquals("−2.10", Units.f(-2.1f, 2)); assertEquals("0", Units.f(-0.2f))
        assertEquals("2.10 W", Units.watts(-2.1f)); assertEquals("18.4 W", Units.watts(18.42f)); assertEquals("7.6 GB", Units.mem(8_160_437_862)); assertEquals("256 GB", Units.disk(256_000_000_000))
        assertEquals("0 kB/s", Units.rate(0f)); assertEquals("19 kB/s", Units.rate(18_900f)); assertEquals("0.56 GHz", Units.mhz(556f)); assertEquals("1.2 MB/s", Units.rate(1_200_000f)); assertEquals("4 h 12 min", Units.span(15_120_000)); assertEquals("30 min", Units.span(1_800_000)); assertEquals("999 MB", Units.disk(999_000_000))
        Units.fahrenheit = true; assertEquals("88.5 °F", Units.temp(31.4f))
    }

    @Test fun `an estimate says so`() {
        assertEquals("≈ 4.5 W", Item("x", "Speed", "4.5 W", kind = Kind.ESTIMATE).shown); assertEquals("4.50 W", Item("x", "Speed", "4.50 W", kind = Kind.MEASURED).shown)
        assertEquals("–", Item("x", "Left", "–", kind = Kind.ESTIMATE).shown)
    }

    @Test fun `a comma in Italian`() { Locale.setDefault(Locale.ITALY); assertEquals("31,4 °C", Units.temp(31.4f)) }
}

class RingTest {
    @Test fun `keeps the newest and enters from the edge`() {
        val r = Ring(4)
        for (k in 1..6) r.add(k * 10L, k.toFloat())
        val t = LongArray(8); val v = FloatArray(8)
        assertEquals(4, r.copy(0, t, v)); assertEquals(listOf(3f, 4f, 5f, 6f), v.take(4))
        // One point from before the window stays, so that the line has somewhere to come from
        assertEquals(3, r.copy(45, t, v)); assertEquals(listOf(4f, 5f, 6f), v.take(3))
    }
}

class BodyTest {
    private fun judge(traits: String = "default", special: Boolean = false, battery: Boolean = true, folds: Boolean = false, calls: Boolean = true, dp: Float = 411f) = Body.judge(traits, special, battery, folds, calls, dp)

    @Test fun `each by its name`() {
        assertEquals(Body.PHONE, judge()); assertEquals(Body.PHONE, judge("phone"))
        assertEquals(Body.TABLET, judge("tablet", calls = false, dp = 800f)); assertEquals(Body.TABLET, judge("tablet", dp = 580f)); assertEquals(Body.TABLET, judge(calls = false, dp = 800f))
        // Open or closed, a folding phone is a phone
        assertEquals(Body.PHONE, judge(folds = true, dp = 700f))
        // A car stereo has a big screen and no battery
        assertEquals(Body.DEVICE, judge(battery = false, calls = false, dp = 600f)); assertEquals(Body.DEVICE, judge(special = true)); assertEquals(Body.DEVICE, judge(calls = false))
    }

    @Test fun `names fit into sentences`() {
        assertEquals("Il tuo tablet sta bene.", Body.name("Il tuo {d} sta bene.", "tablet", "tablet"))
        assertEquals("Dispositivo e Android", Body.name("{D} e Android", "dispositivo", "dispositivi"))
        assertEquals("Phones with two batteries, on this phone", Body.name("{Ds} with two batteries, on this {d}", "phone", "phones"))
    }
}

class FrameTest {
    private fun of(w: Int, h: Int) = io.github.andreiculeva.phonoscope.ui.Frame.of(w, h)

    @Test fun `room decides`() {
        assertEquals(false to 1, of(411, 860).let { it.sidebar to it.columns }) // phone
        assertEquals(false to 2, of(860, 380).let { it.sidebar to it.columns }) // phone on its side
        assertEquals(false to 2, of(800, 1200).let { it.sidebar to it.columns }) // tablet upright
        assertEquals(true to 2, of(1280, 760).let { it.sidebar to it.columns }) // tablet on its side
        assertEquals(true to 3, of(1480, 880).let { it.sidebar to it.columns }) // very large tablet
    }
}
