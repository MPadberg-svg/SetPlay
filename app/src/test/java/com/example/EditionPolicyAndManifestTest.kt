package com.example

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.example.util.EditionPolicy
import com.example.util.EditionResolver
import com.example.util.SetPlayEdition
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class EditionPolicyAndManifestTest {

    @After
    fun tearDown() {
        EditionResolver.runtimeEditionOverride = null
    }

    @Test
    fun t025_editionPolicyCleanlySeparatesPhoneAndTvCapabilities() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val phonePolicy: EditionPolicy = EditionResolver.policyFor(SetPlayEdition.PHONE)
        assertEquals(SetPlayEdition.PHONE, phonePolicy.edition)
        assertTrue("Phone must allow in-app PiP", phonePolicy.allowInAppPip)
        assertTrue("Phone must allow system PiP", phonePolicy.allowSystemPip)
        assertFalse("Phone must not auto-start TV Host", phonePolicy.enableTvHostAutoStart)
        assertEquals(0.18, phonePolicy.coilMemoryCachePercent, 0.0001)
        assertTrue("Phone should enable Coil crossfade", phonePolicy.enableCrossfade)
        assertEquals(12f, phonePolicy.minBodySp, 0.001f)
        assertEquals(10f, phonePolicy.minBadgeSp, 0.001f)

        val tvPolicy: EditionPolicy = EditionResolver.policyFor(SetPlayEdition.TV)
        assertEquals(SetPlayEdition.TV, tvPolicy.edition)
        assertFalse("TV must disable in-app PiP", tvPolicy.allowInAppPip)
        assertFalse("TV must disable system PiP", tvPolicy.allowSystemPip)
        assertTrue("TV must auto-start TV Host", tvPolicy.enableTvHostAutoStart)
        assertEquals(0.10, tvPolicy.coilMemoryCachePercent, 0.0001)
        assertFalse("TV should disable Coil crossfade for low-RAM stability", tvPolicy.enableCrossfade)
        assertEquals(14f, tvPolicy.minBodySp, 0.001f)
        assertEquals(12f, tvPolicy.minBadgeSp, 0.001f)

        // Verify resolvePolicy delegates cleanly to resolveEdition + policyFor
        EditionResolver.runtimeEditionOverride = SetPlayEdition.PHONE
        assertEquals(phonePolicy, EditionResolver.resolvePolicy(context))

        EditionResolver.runtimeEditionOverride = SetPlayEdition.TV
        assertEquals(tvPolicy, EditionResolver.resolvePolicy(context))
    }

    @Test
    fun t025_manifestDeclaresPostNotificationsAndForegroundDataSyncPermissions() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        @Suppress("DEPRECATION")
        val packageInfo = context.packageManager.getPackageInfo(
            context.packageName,
            PackageManager.GET_PERMISSIONS
        )
        val requestedPermissions = packageInfo.requestedPermissions?.toSet().orEmpty()

        assertTrue(
            "AndroidManifest must declare POST_NOTIFICATIONS for Android 13+ notifications",
            requestedPermissions.contains(Manifest.permission.POST_NOTIFICATIONS)
        )
        assertTrue(
            "AndroidManifest must declare FOREGROUND_SERVICE",
            requestedPermissions.contains(Manifest.permission.FOREGROUND_SERVICE)
        )
        assertTrue(
            "AndroidManifest must declare FOREGROUND_SERVICE_DATA_SYNC",
            requestedPermissions.contains(Manifest.permission.FOREGROUND_SERVICE_DATA_SYNC)
        )
    }
}
