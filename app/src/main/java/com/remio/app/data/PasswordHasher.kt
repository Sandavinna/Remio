package com.remio.app.data

import java.security.MessageDigest

object PasswordHasher {
    fun hash(password: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        return digest.digest(password.toByteArray(Charsets.UTF_8)).joinToString("") { b ->
            "%02x".format(b)
        }
    }

    fun verify(password: String, storedHash: String): Boolean = hash(password) == storedHash
}
