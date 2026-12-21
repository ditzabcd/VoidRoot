/*
 * Copyright (c) 2026 OpenManager
 * All Rights Reserved.
 */

package me.zhanghai.android.files.provider.root

import me.zhanghai.android.files.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SuperuserDetectorTest {

    @Test
    fun rootTypesHaveDisplayMetadata() {
        for (type in SuperuserDetector.SuperuserType.values()) {
            assertTrue(type.displayName.isNotBlank())
            assertTrue(type.iconRes != 0)
            assertTrue(type.description.isNotBlank())
        }
        assertEquals(R.drawable.ic_shield_locked, SuperuserDetector.SuperuserType.NONE.iconRes)
    }

    @Test
    fun grantedKernelSuIsReportedAsRoot() {
        val status = SuperuserDetector.SuperuserStatus(
            type = SuperuserDetector.SuperuserType.KERNEL_SU,
            isRootGranted = true,
            suVersion = "11874:KERNELSU",
            managerPackage = "me.weishu.kernelsu",
            detectedBinaryPath = "/dev/kernelsu"
        )

        assertEquals("Superuser: KernelSU", status.title)
        assertEquals("ROOT", status.statusTag)
        assertTrue(status.isRootGranted)
        assertFalse(status.hasDfRoot)
    }

    @Test
    fun rootDisabledInSettingsIsNotReportedAsGranted() {
        val status = SuperuserDetector.SuperuserStatus(
            type = SuperuserDetector.SuperuserType.KERNEL_SU,
            isRootGranted = false,
            isRootEnabledInSettings = false
        )

        assertEquals("KernelSU (Disabled)", status.title)
        assertEquals("DISABLED", status.statusTag)
        assertEquals("Root request is disabled in Settings > Home", status.subtitle)
        assertFalse(status.isRootGranted)
    }

    @Test
    fun installedManagerWithoutGrantIsUnauthorized() {
        val status = SuperuserDetector.SuperuserStatus(
            type = SuperuserDetector.SuperuserType.MAGISK,
            isRootGranted = false,
            managerPackage = "com.topjohnwu.magisk",
            detectedBinaryPath = "/data/adb/magisk"
        )

        assertEquals("Magisk (Unauthorized)", status.title)
        assertEquals("STANDARD", status.statusTag)
        assertEquals("Manager installed but permission not granted", status.subtitle)
    }

    @Test
    fun absentRootUsesStandardStatus() {
        val status = SuperuserDetector.SuperuserStatus(
            type = SuperuserDetector.SuperuserType.NONE,
            isRootGranted = false
        )

        assertEquals("Standard Mode (No Root)", status.title)
        assertEquals("STANDARD", status.statusTag)
        assertFalse(status.isRootGranted)
    }

    @Test
    fun dfRootDetectionUsesCachedStatus() {
        SuperuserDetector.cachedStatus = SuperuserDetector.SuperuserStatus(
            type = SuperuserDetector.SuperuserType.DFROOT,
            isRootGranted = false,
            hasDfRoot = true
        )
        try {
            assertTrue(SuperuserDetector.detectDfRoot(null))
        } finally {
            SuperuserDetector.cachedStatus = null
        }
        assertFalse(SuperuserDetector.detectDfRoot(null))
    }

    @Test
    fun kernelSuDetectionUsesCachedStatus() {
        SuperuserDetector.cachedStatus = SuperuserDetector.SuperuserStatus(
            type = SuperuserDetector.SuperuserType.KERNEL_SU,
            isRootGranted = true
        )
        try {
            assertTrue(SuperuserDetector.isKernelSuDetected(null))
        } finally {
            SuperuserDetector.cachedStatus = null
        }
    }

    @Test
    fun invalidateCacheClearsCachedStatus() {
        SuperuserDetector.cachedStatus = SuperuserDetector.SuperuserStatus(
            type = SuperuserDetector.SuperuserType.KERNEL_SU,
            isRootGranted = true
        )
        SuperuserDetector.invalidateCache()
        assertEquals(null, SuperuserDetector.cachedStatus)
    }
}
