package com.lillink.app.ui

import com.lillink.app.connection.InputError
import com.lillink.app.network.ConnectionFailure

/**
 * User-facing wording for failures and input mistakes. Kept in one place so it can be moved to
 * string resources (for translation) in a single step later.
 */
fun ConnectionFailure.userMessage(): String = when (this) {
    ConnectionFailure.WRONG_CODE ->
        "That code didn't match. Check the code shown on your laptop and try again."
    ConnectionFailure.RESUME_REJECTED ->
        "Your laptop no longer remembers this phone. Enter its pairing code again."
    ConnectionFailure.HOST_BUSY ->
        "Another phone is already connected to this laptop."
    ConnectionFailure.RATE_LIMITED ->
        "Too many attempts. Wait about 30 seconds, then try again."
    ConnectionFailure.AUTH_TIMEOUT ->
        "The laptop didn't answer in time. Check the address and try again."
    ConnectionFailure.PROTOCOL_MISMATCH ->
        "Something answered, but it isn't a compatible Lil Link host. Check the address and port."
    ConnectionFailure.HOST_NOT_VERIFIED ->
        "Couldn't verify the laptop. This may not be your laptop, so only continue if you recognise the address."
    ConnectionFailure.HOST_CLOSED ->
        "The laptop closed the connection."
    ConnectionFailure.CONNECTION_LOST ->
        "The connection was lost."
    ConnectionFailure.UNREACHABLE ->
        "Couldn't reach the laptop. Check that it is on the same Wi-Fi, that the host is running, and that the address and port are right."
}

fun InputError.userMessage(): String = when (this) {
    InputError.INVALID_HOST ->
        "Enter your laptop's local IPv4 address, for example 192.168.1.20."
    InputError.INVALID_PORT ->
        "Enter a port between 1024 and 65535 (the host's default is 8765)."
    InputError.INVALID_CODE ->
        "Enter the 6-digit code shown on your laptop."
}