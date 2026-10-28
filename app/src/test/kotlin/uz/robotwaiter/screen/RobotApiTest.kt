package uz.robotwaiter.screen

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RobotApiTest {
    @Test
    fun allowsTheDriversCalls() {
        assertTrue(RobotApi.allows("GET", "/device/info/brief"))
        assertTrue(RobotApi.allows("GET", "/chassis/current-map"))
        assertTrue(RobotApi.allows("GET", "/maps/26"))
        assertTrue(RobotApi.allows("GET", "/chassis/moves"))
        assertTrue(RobotApi.allows("GET", "/chassis/moves/1203"))
        assertTrue(RobotApi.allows("POST", "/chassis/moves"))
        assertTrue(RobotApi.allows("PATCH", "/chassis/moves/current"))
    }

    @Test
    fun refusesEverythingElse() {
        for ((m, p) in listOf(
            "DELETE" to "/maps/26",
            "POST" to "/app_store/packages",
            "PATCH" to "/system/settings",
            "POST" to "/chassis/moves/../../system/settings",
            "GET" to "/maps/26?x=1",
            "GET" to "/maps/abc",
            "PATCH" to "/chassis/moves/12",
            "POST" to "/services/restart_service",
            "GET" to "",
        )) {
            assertFalse("$m $p", RobotApi.allows(m, p))
        }
    }

    @Test
    fun topicsAreWellFormedNames() {
        assertTrue(RobotApi.allowsTopic("/tracked_pose"))
        assertTrue(RobotApi.allowsTopic("/slam/state"))
        assertFalse(RobotApi.allowsTopic("tracked_pose"))
        assertFalse(RobotApi.allowsTopic("/a/../b"))
        assertFalse(RobotApi.allowsTopic("/A"))
    }

    @Test
    fun normalizesTheRobotsAddress() {
        assertEquals("http://127.0.0.1:8090", RobotApi.normalize(" 127.0.0.1:8090/ "))
        assertEquals("http://10.0.2.2:8090", RobotApi.normalize("http://10.0.2.2:8090"))
        assertNull(RobotApi.normalize("https://10.0.2.2:8090"))
        assertNull(RobotApi.normalize("http://10.0.2.2:8090/api"))
        assertNull(RobotApi.normalize(""))
    }

    @Test
    fun linkFollowsThePagesScheme() {
        assertEquals("ws://192.168.1.20:8088/api/v1/robot-link", ScreenAddress.parse("192.168.1.20:8088")!!.link)
        assertEquals("wss://robot.example.uz/api/v1/robot-link", ScreenAddress.parse("https://robot.example.uz")!!.link)
        assertEquals("https://robot.example.uz/api/v1/robot-link/pair", ScreenAddress.parse("https://robot.example.uz")!!.pair)
    }
}
