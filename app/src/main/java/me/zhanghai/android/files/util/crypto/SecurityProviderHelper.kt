/*
 * Copyright (c) 2021 Hai Zhang <dreaming.in.code.zh@gmail.com>
 * All Rights Reserved.
 */

package me.zhanghai.android.files.util.crypto

import java.security.Security
import org.bouncycastle.jce.provider.BouncyCastleProvider

/** Registers BouncyCastle lazily for local BKS keystore and signing operations. */
object SecurityProviderHelper {
    @Volatile
    private var initialized = false

    fun ensureInitialized() {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val provider = BouncyCastleProvider()
            Security.removeProvider(provider.name)
            Security.addProvider(provider)
            initialized = true
        }
    }
}
