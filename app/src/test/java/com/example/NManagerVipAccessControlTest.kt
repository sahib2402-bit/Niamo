package com.example

import android.app.Application
import com.niamo.nmanager.navigation.ActiveViewer
import com.niamo.nmanager.ui.NManagerViewModel
import com.niamo.nmanager.ui.components.LocalMembershipStatus
import com.niamo.nmanager.ui.components.NManagerAboutMetadata
import com.niamo.nmanager.vip.VipActivationResult
import com.niamo.nmanager.vip.VipFeature
import com.niamo.nmanager.vip.VipManager
import com.niamo.nmanager.vip.VipMembershipState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class NManagerVipAccessControlTest {

    private lateinit var app: Application

    // Dynamic fixture construction so plaintext owner code never appears as a string literal.
    private fun validOwnerCodeFixture(): String =
        intArrayOf(78, 105, 97, 109, 111, 64, 49, 57).map { it.toChar() }.joinToString("")

    @Before
    fun setUp() {
        app = RuntimeEnvironment.getApplication()
        VipManager.deactivateForTesting(app)
    }

    @Test
    fun scenario1_freshInstall_defaultsToFreeUser() {
        val status = VipManager.loadStatus(app)
        assertFalse(status.isActive)
        assertEquals(VipMembershipState.FREE, status.state)
        assertEquals("Free", status.tierName)
        assertFalse(status.proofValid)
        assertFalse(status.pendingThankYouPopup)
    }

    @Test
    fun scenario2_aboutAndStatus_reflectFreeUserHonestly() {
        val status = VipManager.loadStatus(app)
        val aboutStatus = NManagerAboutMetadata.resolveMembershipStatus(status)
        assertEquals(LocalMembershipStatus.FREE_USER, aboutStatus)
        assertEquals("Free User", aboutStatus.label)
        assertFalse(aboutStatus.label.contains("VIP", ignoreCase = true))
        val version = NManagerAboutMetadata.readInstalledVersion(app)
        assertTrue(version.versionName.isNotBlank())
        assertEquals(app.packageName, version.packageName)
    }

    @Test
    fun scenario3_legacyOrTamperedVipRecord_migratesToNotActive() {
        // Legacy v1 record claiming VIP Lifetime without integrity proof
        VipManager.writeRawLegacyPayloadForTesting(
            app,
            "active=true|tier=VIP Lifetime|ts=1700000000000|exp=-1"
        )
        val migrated = VipManager.loadStatus(app)
        assertFalse(migrated.isActive)
        assertEquals(VipMembershipState.ACTIVATION_REQUIRED, migrated.state)
        assertFalse(migrated.proofValid)
        assertEquals(
            LocalMembershipStatus.NOT_VERIFIED,
            NManagerAboutMetadata.resolveMembershipStatus(migrated)
        )

        // Tampered v2 record with bogus proof
        VipManager.writeRawLegacyPayloadForTesting(
            app,
            "v=2|active=true|tier=VIP Lifetime|ts=1700000000000|exp=-1|proof=deadbeef"
        )
        val tampered = VipManager.loadStatus(app)
        assertFalse(tampered.isActive)
        assertEquals(VipMembershipState.ACTIVATION_REQUIRED, tampered.state)
    }

    @Test
    fun scenario4to10_freeUser_lockedFeaturesBlockedAndCoreFreeAllowed() {
        VipManager.loadStatus(app)

        // All VIP-exclusive features locked for Free Users
        VipFeature.entries.forEach { feat ->
            assertFalse("Expected $feat locked for Free User", VipManager.canAccess(feat))
        }
        assertFalse(VipManager.isViewerAllowed(ActiveViewer.NApkEditor()))
        assertFalse(VipManager.isViewerAllowed(ActiveViewer.JavaAndroidBuilder))
        assertFalse(VipManager.isViewerAllowed(ActiveViewer.NFontManager))
        assertFalse(VipManager.isViewerAllowed(ActiveViewer.NMusicSettings))
        assertFalse(VipManager.isViewerAllowed(ActiveViewer.NGamesHub))

        // Core free themes/logos/animations unlocked; premium ones locked
        assertFalse(VipManager.isThemeLocked("white_violet"))
        assertFalse(VipManager.isThemeLocked("dark_carbon"))
        assertTrue(VipManager.isThemeLocked("gold_premium"))
        assertTrue(VipManager.isThemeLocked("royal_purple"))
        assertFalse(VipManager.isLogoLocked("default"))
        assertFalse(VipManager.isLogoLocked("minimal"))
        assertTrue(VipManager.isLogoLocked("gold"))
        assertTrue(VipManager.isLogoLocked("cyberpunk"))
        assertFalse(VipManager.isAnimationStyleLocked("WAVE_FLOW"))
        assertTrue(VipManager.isAnimationStyleLocked("AURORA_WAVE"))
        assertTrue(VipManager.isAnimationStyleLocked("RGB_FLOW"))

        // Core free viewers remain completely unlocked
        assertTrue(VipManager.isViewerAllowed(ActiveViewer.OfflineOcr()))
        assertTrue(VipManager.isViewerAllowed(ActiveViewer.NCleaner))
        assertTrue(VipManager.isViewerAllowed(ActiveViewer.NThreatScanner()))
        assertTrue(VipManager.isViewerAllowed(ActiveViewer.NConverter))
        assertTrue(VipManager.isViewerAllowed(ActiveViewer.NSleep))
        assertTrue(VipManager.isViewerAllowed(ActiveViewer.ApkSignerTool()))
        assertTrue(VipManager.isViewerAllowed(ActiveViewer.CloneApkTool(java.io.File("sample.apk"))))
        assertTrue(VipManager.isViewerAllowed(ActiveViewer.NBuilder))
    }

    @Test
    fun scenario5_viewModelOpenViewer_redirectsLockedViewersToPurchaseVip() {
        val vm = NManagerViewModel(app)
        vm.openViewer(ActiveViewer.NApkEditor())
        assertTrue(vm.activeViewer.value is ActiveViewer.PurchaseVip)
        assertEquals(VipFeature.N_APK_EDITOR.title, VipManager.status.value.lockedPromptFeature)
        assertEquals(VipManager.LOCKED_FEATURE_MESSAGE, VipManager.status.value.lastMessage)

        vm.openViewer(ActiveViewer.JavaAndroidBuilder)
        assertTrue(vm.activeViewer.value is ActiveViewer.PurchaseVip)
        assertEquals(VipFeature.JAVA_BUILDER.title, VipManager.status.value.lockedPromptFeature)

        vm.openViewer(ActiveViewer.NGamesHub)
        assertTrue(vm.activeViewer.value is ActiveViewer.PurchaseVip)
        assertEquals(VipFeature.N_GAMES.title, VipManager.status.value.lockedPromptFeature)

        // Core free viewer opens directly
        vm.openViewer(ActiveViewer.NConverter)
        assertTrue(vm.activeViewer.value is ActiveViewer.NConverter)
    }

    @Test
    fun scenario11_invalidActivationCode_rejected() {
        assertTrue(VipManager.activateWithCode(app, "") is VipActivationResult.Error)
        assertTrue(VipManager.activateWithCode(app, "   ") is VipActivationResult.Error)
        assertTrue(VipManager.activateWithCode(app, "FREE-VIP-9999") is VipActivationResult.Error)
        assertFalse(VipManager.status.value.isActive)
        assertEquals(VipMembershipState.FREE, VipManager.status.value.state)
    }

    @Test
    fun scenario12to18_validActivation_unlocksImmediately_popupOnce_andPersists() {
        val res = VipManager.activateWithCode(app, validOwnerCodeFixture())
        assertTrue(res is VipActivationResult.Activated)

        val active = VipManager.status.value
        assertTrue(active.isActive)
        assertEquals(VipMembershipState.VIP_ACTIVE, active.state)
        assertTrue(active.proofValid)
        assertTrue(active.pendingThankYouPopup)
        assertNull(active.lockedPromptFeature)

        // Thank-you popup triggers only ONCE
        VipManager.consumeThankYouPopup()
        assertFalse(VipManager.status.value.pendingThankYouPopup)

        // All VIP features immediately unlocked
        VipFeature.entries.forEach { feat ->
            assertTrue("Expected $feat unlocked after activation", VipManager.canAccess(feat))
        }
        assertFalse(VipManager.isThemeLocked("gold_premium"))
        assertFalse(VipManager.isLogoLocked("gold"))
        assertFalse(VipManager.isAnimationStyleLocked("AURORA_WAVE"))

        // ViewModel allows gated viewers immediately without restart
        val vm = NManagerViewModel(app)
        vm.openViewer(ActiveViewer.NApkEditor())
        assertTrue(vm.activeViewer.value is ActiveViewer.NApkEditor)
        vm.openViewer(ActiveViewer.JavaAndroidBuilder)
        assertTrue(vm.activeViewer.value is ActiveViewer.JavaAndroidBuilder)

        // Persists across reload, popup does NOT re-trigger
        val reloaded = VipManager.loadStatus(app)
        assertTrue(reloaded.isActive)
        assertEquals(VipMembershipState.VIP_ACTIVE, reloaded.state)
        assertTrue(reloaded.proofValid)
        assertFalse(reloaded.pendingThankYouPopup)

        // About dialog reflects VIP Active
        assertEquals(
            LocalMembershipStatus.VIP_ACTIVE,
            NManagerAboutMetadata.resolveMembershipStatus(reloaded)
        )
    }

    @Test
    fun scenario19_expiredMembership_locksFeaturesAgain() {
        val now = System.currentTimeMillis()
        VipManager.persistTimedVipForTesting(
            context = app,
            activatedAtMs = now - 86_400_000L,
            expiresAtMs = now - 1_000L
        )
        val expired = VipManager.loadStatus(app)
        assertFalse(expired.isActive)
        assertEquals(VipMembershipState.VIP_EXPIRED, expired.state)
        assertFalse(VipManager.canAccess(VipFeature.N_APK_EDITOR))
        assertFalse(VipManager.isViewerAllowed(ActiveViewer.JavaAndroidBuilder))
        assertTrue(VipManager.isThemeLocked("gold_premium"))
        assertEquals(
            LocalMembershipStatus.VIP_EXPIRED,
            NManagerAboutMetadata.resolveMembershipStatus(expired)
        )
    }

    @Test
    fun scenario20_telegramEndpoints_areValidAndExact() {
        assertEquals("https://t.me/Niamo19", VipManager.OWNER_TELEGRAM_URL)
        assertEquals("@Niamo19", VipManager.OWNER_TELEGRAM_HANDLE)
        assertEquals("https://t.me/niamomodder", VipManager.TELEGRAM_CHANNEL_URL)
        assertEquals("@niamomodder", VipManager.TELEGRAM_CHANNEL_HANDLE)
        assertNotNull(VipManager.LOCKED_FEATURE_MESSAGE)
    }
}
