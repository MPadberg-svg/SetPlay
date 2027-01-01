package com.example

import com.example.data.sync.VaultBackupCrypto
import com.example.data.sync.VaultBackupManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class VaultBackupPh47Test {

    private fun resolveRepoFile(relativePath: String): File {
        val candidates = listOf(
            File(relativePath),
            File("..", relativePath)
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Could not locate $relativePath from ${File(".").absolutePath}")
    }

    @Test
    fun encryptAndDecryptVaultJson_roundTripAndDistinctSaltIv() {
        val sampleJson = """{"schemaVersion":1,"playlists":[{"name":"Cinema Pro","serverUrl":"https://iptv.example.com"}],"favoriteTeams":[{"teamId":"42","teamName":"Arsenal"}]}"""
        val passphrase = "SetPlay-Vault-2026!"

        val envelope1 = VaultBackupCrypto.encryptVaultJson(
            plaintextJson = sampleJson,
            passphrase = passphrase,
            appVersion = "2.20.0",
            createdAtMs = 1_750_000_000_000L,
            iterations = VaultBackupCrypto.MIN_ITERATIONS
        )
        val envelope2 = VaultBackupCrypto.encryptVaultJson(
            plaintextJson = sampleJson,
            passphrase = passphrase,
            appVersion = "2.20.0",
            createdAtMs = 1_750_000_000_000L,
            iterations = VaultBackupCrypto.MIN_ITERATIONS
        )

        assertTrue(envelope1.contains("\"magic\":\"${VaultBackupCrypto.MAGIC}\""))
        assertTrue(envelope1.contains("\"formatVersion\":${VaultBackupCrypto.FORMAT_VERSION}"))
        assertTrue(envelope1.contains("\"kdf\":\"${VaultBackupCrypto.KDF_ALGORITHM}\""))
        assertNotEquals("Each encryption must generate a fresh salt/IV", envelope1, envelope2)

        val decrypted1 = VaultBackupCrypto.decryptVaultJson(envelope1, passphrase)
        val decrypted2 = VaultBackupCrypto.decryptVaultJson(envelope2, passphrase)
        assertTrue(decrypted1.isSuccess)
        assertTrue(decrypted2.isSuccess)
        assertEquals(sampleJson, decrypted1.getOrThrow())
        assertEquals(sampleJson, decrypted2.getOrThrow())
    }

    @Test
    fun decryptWithWrongPassphrase_failsCleanly() {
        val envelope = VaultBackupCrypto.encryptVaultJson(
            plaintextJson = """{"schemaVersion":1,"playlists":[]}""",
            passphrase = "correct-passphrase",
            iterations = VaultBackupCrypto.MIN_ITERATIONS
        )

        val result = VaultBackupCrypto.decryptVaultJson(envelope, "wrong-passphrase")
        assertTrue(result.isFailure)
        val message = result.exceptionOrNull()?.message.orEmpty()
        assertTrue("Expected Incorrect passphrase error, got: $message", message.contains("Incorrect passphrase"))
    }

    @Test
    fun decryptWithTamperedCiphertext_failsGcmAuthentication() {
        val envelope = VaultBackupCrypto.encryptVaultJson(
            plaintextJson = """{"schemaVersion":1,"playlists":[{"name":"Main"}]}""",
            passphrase = "vault-secret-99",
            iterations = VaultBackupCrypto.MIN_ITERATIONS
        )

        val marker = "\"ciphertextBase64\":\""
        val start = envelope.indexOf(marker) + marker.length
        assertTrue(start > marker.length)
        val flippedChar = if (envelope[start] == 'A') 'B' else 'A'
        val tampered = envelope.substring(0, start) + flippedChar + envelope.substring(start + 1)

        val result = VaultBackupCrypto.decryptVaultJson(tampered, "vault-secret-99")
        assertTrue("Tampered ciphertext must fail AES-GCM auth tag check", result.isFailure)
    }

    @Test
    fun encryptRejectsShortPassphrase() {
        var threw = false
        try {
            VaultBackupCrypto.encryptVaultJson(
                plaintextJson = "{}",
                passphrase = "12345",
                iterations = VaultBackupCrypto.MIN_ITERATIONS
            )
        } catch (_: IllegalArgumentException) {
            threw = true
        }
        assertTrue("Passphrase shorter than ${VaultBackupCrypto.MIN_PASSPHRASE_LENGTH} chars must be rejected", threw)
    }

    @Test
    fun backupFileNameAndPlaylistKey_areWellFormed() {
        val fileName = VaultBackupManager.defaultBackupFileName(1_750_000_000_000L)
        assertTrue(fileName.startsWith("setplay_vault_"))
        assertTrue(fileName.endsWith(".setplay"))

        val key = VaultBackupManager.playlistStableKey(" HTTPS://TV.Example.com ", " Alice ", "xtream")
        assertEquals("https://tv.example.com|alice|XTREAM", key)
    }

    @Test
    fun playlistsScreenAndMainViewModel_preserveVaultBackupContracts() {
        val playlistsSource = resolveRepoFile(
            "app/src/main/java/com/example/ui/playlists/PlaylistsScreen.kt"
        ).readText()
        assertTrue(playlistsSource.contains("vault_backup_card"))
        assertTrue(playlistsSource.contains("vault_backup_export_btn"))
        assertTrue(playlistsSource.contains("vault_backup_import_btn"))
        assertTrue(playlistsSource.contains("vault_backup_passphrase_dialog"))
        assertTrue(playlistsSource.contains("ActivityNotFoundException"))
        assertTrue(playlistsSource.contains("runCatching"))
        assertTrue(playlistsSource.contains("fun formatExpirationDate"))
        assertTrue(playlistsSource.contains("active_account_info_stream_btn"))

        val vmSource = resolveRepoFile(
            "app/src/main/java/com/example/ui/viewmodel/MainViewModel.kt"
        ).readText()
        assertTrue(vmSource.contains("val vaultBackupState"))
        assertTrue(vmSource.contains("fun exportEncryptedVaultToUri"))
        assertTrue(vmSource.contains("fun importEncryptedVaultFromUri"))
        assertTrue(vmSource.contains("fun resetVaultBackupState"))
    }
}
