package com.heybuddy.server.setup

import com.heybuddy.server.process.ProcessResult
import com.heybuddy.server.tailscale.TailscaleStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TailscaleTest {

    private fun fixture(name: String): String {
        return javaClass.getResourceAsStream("/tailscale/$name")!!.bufferedReader().use { it.readText() }
    }

    @Test
    fun readsARunningMac() {
        val status = TailscaleStatus.parse(fixture("status-running.json"))!!

        assertTrue(status.isRunning)
        assertEquals("100.64.12.34", status.ipv4)
        assertEquals("studio-mac.example-tailnet.ts.net", status.magicDnsName)
        assertEquals("studio-mac", status.machineName)
    }

    @Test
    fun readsASignedOutMacWithItsSignInPage() {
        val status = TailscaleStatus.parse(fixture("status-needs-login.json"))!!

        assertFalse(status.isRunning)
        assertTrue(status.needsLogin)
        assertNull(status.ipv4)
        assertNull(status.magicDnsName)
        assertEquals("https://login.tailscale.com/a/0123456789abcd", status.authUrl)
    }

    @Test
    fun skipsWarningsBeforeTheJson() {
        val status = TailscaleStatus.parse(fixture("status-stopped.txt"))!!

        assertTrue(status.isStopped)
        assertEquals("100.64.12.34", status.ipv4)
    }

    @Test
    fun returnsNullWhenTheDaemonIsNotRunning() {
        assertNull(TailscaleStatus.parse("failed to connect to local tailscaled; it doesn't appear to be running"))
        assertNull(TailscaleStatus.parse("{ broken"))
    }

    @Test
    fun trustsOnlyTailscalesInstallerCertificate() {
        val accepted = """
            /tmp/x/Tailscale.pkg: accepted
            source=Notarized Developer ID
            origin=Developer ID Installer: Tailscale Inc. (W5364U7YZB)
        """.trimIndent()
        val otherOrigin = accepted.replace("Tailscale Inc. (W5364U7YZB)", "Evil Corp (AAAAAAAAAA)")
        val rejected = "/tmp/x/Tailscale.pkg: rejected\nsource=no usable signature"

        assertTrue(TailscaleInstaller.isTrustedSignature(ProcessResult(exitCode = 0, output = accepted)))
        assertFalse(TailscaleInstaller.isTrustedSignature(ProcessResult(exitCode = 0, output = otherOrigin)))
        assertFalse(TailscaleInstaller.isTrustedSignature(ProcessResult(exitCode = 3, output = rejected)))
        assertFalse(TailscaleInstaller.isTrustedSignature(ProcessResult(exitCode = 3, output = accepted)))
    }

    @Test
    fun quotesThePackagePathForAppleScriptAndTheShell() {
        val script = TailscaleInstaller.adminInstallScript("/tmp/a \"b\"\\c/Tailscale.pkg")

        assertEquals(
            "do shell script \"/usr/sbin/installer -pkg \" & quoted form of \"/tmp/a \\\"b\\\"\\\\c/Tailscale.pkg\" & " +
                "\" -target /\" with administrator privileges",
            script
        )
    }
}
