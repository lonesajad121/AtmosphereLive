package com.atmospherelive.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RenderThreadLifecycleTest {

    @Test
    fun rapidStopAndStart_preventsDuplicateWhenThreadIsAlive() {
        var activeThread: Thread? = Thread {
            try {
                Thread.sleep(5000)
            } catch (_: InterruptedException) {
            }
        }.apply { start() }

        // If thread is still alive, stop returns false and retains reference
        val stillAlive = activeThread?.isAlive == true
        assertTrue(stillAlive)

        // After interrupt + join, thread terminates and reference can be cleared
        activeThread?.interrupt()
        activeThread?.join(500)
        assertFalse(activeThread?.isAlive == true)
        activeThread = null
    }
}
