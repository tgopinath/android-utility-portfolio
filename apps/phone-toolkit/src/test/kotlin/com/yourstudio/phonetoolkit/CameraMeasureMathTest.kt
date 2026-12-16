package com.yourstudio.phonetoolkit

import com.yourstudio.phonetoolkit.domain.LengthUnit
import com.yourstudio.phonetoolkit.domain.MeasureMath
import com.yourstudio.phonetoolkit.domain.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.Locale

class CameraMeasureMathTest {
    @Test fun distancesAndPaths() {
        assertEquals(5.0, MeasureMath.distance(Vec3(0.0, 0.0, 0.0), Vec3(3.0, 4.0, 0.0)), 1e-12)
        assertEquals(2.0, MeasureMath.pathLength(listOf(Vec3(0.0, 0.0, 0.0), Vec3(1.0, 0.0, 0.0), Vec3(1.0, 0.0, 1.0))), 1e-12)
    }

    @Test fun areaWorksInAnyPlane() {
        // A 2 m × 3 m rectangle on the floor (y = 0) and the same on a wall (z = -1).
        val floor = listOf(Vec3(0.0, 0.0, 0.0), Vec3(2.0, 0.0, 0.0), Vec3(2.0, 0.0, 3.0), Vec3(0.0, 0.0, 3.0))
        assertEquals(6.0, MeasureMath.area(floor), 1e-12)
        val wall = listOf(Vec3(0.0, 0.0, -1.0), Vec3(2.0, 0.0, -1.0), Vec3(2.0, 3.0, -1.0), Vec3(0.0, 3.0, -1.0))
        assertEquals(6.0, MeasureMath.area(wall), 1e-12)
        // Triangle tilted at 45°: legs 1 and √2 -> area √2/2.
        assertEquals(Math.sqrt(2.0) / 2, MeasureMath.area(listOf(Vec3(0.0, 0.0, 0.0), Vec3(1.0, 0.0, 0.0), Vec3(0.0, 1.0, 1.0))), 1e-12)
        assertEquals(0.0, MeasureMath.area(floor.take(2)), 0.0)
    }

    @Test fun formatting() {
        Locale.setDefault(Locale.US)
        assertEquals("123.4 cm", MeasureMath.format(1.234, LengthUnit.CM))
        assertEquals("39.4 in", MeasureMath.format(1.0, LengthUnit.INCH))
        assertEquals("10.76 ft²", MeasureMath.formatArea(1.0, LengthUnit.FT))
    }

    @Test fun cameraElevationFromGravity() {
        assertEquals(0.0, MeasureMath.cameraElevation(0f, 9.81f, 0f), 1e-9)  // upright, looking at the horizon
        assertEquals(-90.0, MeasureMath.cameraElevation(0f, 0f, 9.81f), 1e-9) // flat, screen up: camera looks at the floor
        val r = Math.toRadians(30.0) // tilted so the camera looks 30° down
        assertEquals(-30.0, MeasureMath.cameraElevation(0f, (9.81 * Math.cos(r)).toFloat(), (9.81 * Math.sin(r)).toFloat()), 1e-4)
    }

    @Test fun heightAndDistanceByAngles() {
        // Eye at 1.5 m, base 45° down -> 1.5 m away; top 45° up -> 1.5 + 1.5 = 3 m tall.
        val d = MeasureMath.groundDistance(1.5, -45.0)
        assertEquals(1.5, d, 1e-9)
        assertEquals(3.0, MeasureMath.objectHeight(1.5, d, 45.0), 1e-9)
        // Top below eye level: a 1 m table 3 m away seen 9.46° down.
        assertEquals(1.0, MeasureMath.objectHeight(1.5, 3.0, -Math.toDegrees(Math.atan(0.5 / 3))), 1e-9)
        assertThrows(IllegalArgumentException::class.java) { MeasureMath.groundDistance(1.5, 10.0) }
    }
}
