package com.turbooptimizer.antivirus

import com.turbooptimizer.antivirus.engine.RuleDetector
import com.turbooptimizer.antivirus.engine.riskOf
import com.turbooptimizer.antivirus.engine.statusOf
import com.turbooptimizer.antivirus.model.ComponentInfo
import com.turbooptimizer.antivirus.model.ComponentKind
import com.turbooptimizer.antivirus.model.Finding
import com.turbooptimizer.antivirus.model.PackageSnapshot
import com.turbooptimizer.antivirus.model.ScanSource
import com.turbooptimizer.antivirus.model.Severity
import com.turbooptimizer.antivirus.model.ThreatStatus
import com.turbooptimizer.antivirus.rules.ThreatDatabase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AntivirusRulesTest {

    private val p = "android.permission."

    private fun snapshot(
        permissions: List<String> = emptyList(),
        components: List<ComponentInfo> = emptyList(),
        targetSdk: Int? = 34,
        isSystem: Boolean = false,
        installer: String? = "com.android.vending",
        source: ScanSource = ScanSource.INSTALLED_APP,
        apkSha256: String? = null,
    ) = PackageSnapshot(
        source = source,
        packageName = "com.example.app",
        label = "Example",
        path = "/data/app/example/base.apk",
        sizeBytes = 1024,
        versionName = "1.0",
        minSdk = 26,
        targetSdk = targetSdk,
        installTime = null,
        updateTime = null,
        isSystem = isSystem,
        installer = installer,
        permissions = permissions,
        components = components,
        signers = null,
        apkSha256 = apkSha256,
    )

    private fun detect(s: PackageSnapshot): List<String> =
        RuleDetector(ThreatDatabase.rules).inspect(s).map { it.ruleId }

    @Test
    fun cleanAppHasNoFindings() {
        val s = snapshot(permissions = listOf(p + "INTERNET"))
        assertEquals(emptyList<String>(), detect(s))
        assertEquals(ThreatStatus.SAFE, statusOf(emptyList()))
        assertEquals(0, riskOf(emptyList()))
    }

    @Test
    fun smsReadAndSendIsDetected() {
        val s = snapshot(permissions = listOf(p + "READ_SMS", p + "SEND_SMS"))
        assertTrue("SMS_READ_SEND" in detect(s))
    }

    @Test
    fun smsAloneIsNotEnoughForCombinationRule() {
        val s = snapshot(permissions = listOf(p + "READ_SMS"))
        assertTrue("SMS_READ_SEND" !in detect(s))
    }

    @Test
    fun accessibilityWithOverlayIsHighRisk() {
        val s = snapshot(
            permissions = listOf(p + "SYSTEM_ALERT_WINDOW"),
            components = listOf(ComponentInfo(ComponentKind.SERVICE, "com.example.A11y", p + "BIND_ACCESSIBILITY_SERVICE")),
        )
        val findings = RuleDetector(ThreatDatabase.rules).inspect(s)
        assertTrue(findings.any { it.ruleId == "ACCESSIBILITY_OVERLAY" && it.severity == Severity.HIGH })
        assertEquals(ThreatStatus.HIGH_RISK, statusOf(findings))
    }

    @Test
    fun componentWithoutRequiredPermissionIsIgnored() {
        val s = snapshot(components = listOf(ComponentInfo(ComponentKind.SERVICE, "com.example.Sync", null)))
        assertTrue("ACCESSIBILITY_SERVICE" !in detect(s))
    }

    @Test
    fun userOnlyRulesDoNotApplyToSystemApps() {
        val s = snapshot(targetSdk = 23, isSystem = true)
        assertTrue("OLD_TARGET_SDK" !in detect(s))
    }

    @Test
    fun oldTargetSdkIsDetectedForUserApps() {
        val s = snapshot(targetSdk = 23, isSystem = false)
        assertTrue("OLD_TARGET_SDK" in detect(s))
    }

    @Test
    fun storeInstallersAreNotFlagged() {
        val s = snapshot(installer = "com.android.vending")
        assertTrue("OUTSIDE_STORE" !in detect(s))
    }

    @Test
    fun manualInstallIsInformativeLowRisk() {
        val s = snapshot(installer = null)
        val findings = RuleDetector(ThreatDatabase.rules).inspect(s)
        assertTrue(findings.any { it.ruleId == "OUTSIDE_STORE" && it.severity == Severity.LOW })
        assertEquals(ThreatStatus.SUSPICIOUS, statusOf(findings))
    }

    @Test
    fun emptyHashListsNeverMatch() {
        // Por defecto no hay firmas ni hashes incluidos: las reglas correspondientes no deben disparar.
        val s = snapshot(apkSha256 = "00ff")
        val ids = detect(s)
        assertTrue("KNOWN_BAD_HASH" !in ids)
        assertTrue("KNOWN_BAD_SIGNER" !in ids)
    }

    @Test
    fun riskScoreIsCappedAt100() {
        val many = List(10) { Finding("r$it", "R$it", Severity.HIGH, "x", "y") }
        assertEquals(100, riskOf(many))
    }

    @Test
    fun riskScoreSumsSeverityWeights() {
        val f = listOf(
            Finding("a", "A", Severity.LOW, "x", "y"),
            Finding("b", "B", Severity.MEDIUM, "x", "y"),
        )
        assertEquals(Severity.LOW.weight + Severity.MEDIUM.weight, riskOf(f))
    }

    @Test
    fun apkFileSourceNeverTriggersInstallerRule() {
        val s = snapshot(source = ScanSource.APK_FILE, installer = null)
        assertTrue("OUTSIDE_STORE" !in detect(s))
    }
}
