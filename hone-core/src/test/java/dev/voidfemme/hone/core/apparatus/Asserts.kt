package dev.voidfemme.hone.core.apparatus

// kotlin.test-style asserts on top of JUnit 4, so the apparatus tests keep their original shape.
fun assertEquals(expected: Any?, actual: Any?, message: String? = null) = org.junit.Assert.assertEquals(message, expected, actual)
fun assertEquals(expected: Float, actual: Float, absoluteTolerance: Float, message: String? = null) =
    org.junit.Assert.assertEquals(message, expected, actual, absoluteTolerance)
fun assertTrue(actual: Boolean, message: String? = null) = org.junit.Assert.assertTrue(message, actual)
fun assertFalse(actual: Boolean, message: String? = null) = org.junit.Assert.assertFalse(message, actual)
fun <T : Any> assertNotNull(actual: T?, message: String? = null): T { org.junit.Assert.assertNotNull(message, actual); return actual!! }
fun assertNull(actual: Any?, message: String? = null) = org.junit.Assert.assertNull(message, actual)
