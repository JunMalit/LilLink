package com.lillink.app.network

import org.junit.Assert.assertEquals
import org.junit.Test

class ConnectionFailureTest {

    @Test
    fun errorCodesMapPerMethod() {
        val pair = ProtocolConstants.METHOD_PAIR
        val resume = ProtocolConstants.METHOD_RESUME
        assertEquals(ConnectionFailure.WRONG_CODE, ConnectionFailure.fromErrorCode("AUTH_FAILED", pair))
        assertEquals(ConnectionFailure.RESUME_REJECTED, ConnectionFailure.fromErrorCode("AUTH_FAILED", resume))
        assertEquals(ConnectionFailure.RESUME_REJECTED, ConnectionFailure.fromErrorCode("RESUME_REJECTED", pair))
        assertEquals(ConnectionFailure.HOST_BUSY, ConnectionFailure.fromErrorCode("BUSY", pair))
        assertEquals(ConnectionFailure.RATE_LIMITED, ConnectionFailure.fromErrorCode("RATE_LIMITED", resume))
        assertEquals(ConnectionFailure.AUTH_TIMEOUT, ConnectionFailure.fromErrorCode("AUTH_TIMEOUT", pair))
        assertEquals(ConnectionFailure.PROTOCOL_MISMATCH, ConnectionFailure.fromErrorCode("BAD_MESSAGE", pair))
        assertEquals(ConnectionFailure.PROTOCOL_MISMATCH, ConnectionFailure.fromErrorCode("UNSUPPORTED_VERSION", pair))
        assertEquals(ConnectionFailure.PROTOCOL_MISMATCH, ConnectionFailure.fromErrorCode("WHO_KNOWS", pair))
    }

    @Test
    fun closeCodesMapToFailures() {
        val pair = ProtocolConstants.METHOD_PAIR
        val resume = ProtocolConstants.METHOD_RESUME
        assertEquals(ConnectionFailure.HOST_CLOSED, ConnectionFailure.fromCloseCode(1000, pair))
        assertEquals(ConnectionFailure.HOST_CLOSED, ConnectionFailure.fromCloseCode(1001, pair))
        assertEquals(ConnectionFailure.WRONG_CODE, ConnectionFailure.fromCloseCode(4001, pair))
        assertEquals(ConnectionFailure.RESUME_REJECTED, ConnectionFailure.fromCloseCode(4001, resume))
        assertEquals(ConnectionFailure.PROTOCOL_MISMATCH, ConnectionFailure.fromCloseCode(4002, pair))
        assertEquals(ConnectionFailure.HOST_BUSY, ConnectionFailure.fromCloseCode(4003, pair))
        assertEquals(ConnectionFailure.RATE_LIMITED, ConnectionFailure.fromCloseCode(4004, pair))
        assertEquals(ConnectionFailure.CONNECTION_LOST, ConnectionFailure.fromCloseCode(1011, pair))
        assertEquals(ConnectionFailure.CONNECTION_LOST, ConnectionFailure.fromCloseCode(1006, pair))
        assertEquals(ConnectionFailure.CONNECTION_LOST, ConnectionFailure.fromCloseCode(9999, pair))
    }
}