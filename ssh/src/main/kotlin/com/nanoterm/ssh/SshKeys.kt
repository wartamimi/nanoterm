package com.nanoterm.ssh

import net.schmizz.sshj.common.Buffer
import net.schmizz.sshj.userauth.keyprovider.KeyProvider
import net.schmizz.sshj.userauth.keyprovider.KeyProviderUtil
import net.schmizz.sshj.userauth.keyprovider.KeyFormat
import net.schmizz.sshj.userauth.password.PasswordUtils
import net.schmizz.sshj.DefaultConfig
import net.schmizz.sshj.SSHClient
import org.bouncycastle.crypto.AsymmetricCipherKeyPair
import org.bouncycastle.crypto.generators.Ed25519KeyPairGenerator
import org.bouncycastle.crypto.params.Ed25519KeyGenerationParameters
import org.bouncycastle.crypto.util.OpenSSHPrivateKeyUtil
import org.bouncycastle.crypto.util.OpenSSHPublicKeyUtil
import org.bouncycastle.crypto.util.PrivateKeyFactory
import org.bouncycastle.crypto.util.PublicKeyFactory
import java.io.StringReader
import java.security.KeyPairGenerator
import java.security.SecureRandom
import java.util.Base64

enum class SshKeyAlgorithm(val displayName: String) { ED25519("Ed25519"), RSA_4096("RSA 4096") }

/** A key pair in OpenSSH formats. [privateKeyPem] is unencrypted: the app encrypts it at rest with the Android Keystore. */
class GeneratedKey(val algorithm: SshKeyAlgorithm, val privateKeyPem: String, val publicKeyLine: String, val fingerprintSha256: String)

data class ImportedKeyInfo(val keyType: String, val publicKeyLine: String, val fingerprintSha256: String, val encrypted: Boolean)

object SshKeys {

    init { SshSecurity.install() }

    fun generate(algorithm: SshKeyAlgorithm, comment: String = "nanoterm"): GeneratedKey {
        val pair: AsymmetricCipherKeyPair = when (algorithm) {
            SshKeyAlgorithm.ED25519 -> Ed25519KeyPairGenerator().run {
                init(Ed25519KeyGenerationParameters(SecureRandom()))
                generateKeyPair()
            }
            SshKeyAlgorithm.RSA_4096 -> {
                val jca = KeyPairGenerator.getInstance("RSA").apply { initialize(4096, SecureRandom()) }.generateKeyPair()
                AsymmetricCipherKeyPair(PublicKeyFactory.createKey(jca.public.encoded), PrivateKeyFactory.createKey(jca.private.encoded))
            }
        }
        val privateBlob = OpenSSHPrivateKeyUtil.encodePrivateKey(pair.private)
        val pem = when (algorithm) {
            SshKeyAlgorithm.ED25519 -> pem("OPENSSH PRIVATE KEY", privateBlob)
            SshKeyAlgorithm.RSA_4096 -> pem("RSA PRIVATE KEY", privateBlob) // PKCS#1, which OpenSSHPrivateKeyUtil emits for RSA
        }
        val publicBlob = OpenSSHPublicKeyUtil.encodePublicKey(pair.public)
        val type = Buffer.PlainBuffer(publicBlob).readString()
        val line = "$type ${Base64.getEncoder().encodeToString(publicBlob)} $comment"
        return GeneratedKey(algorithm, pem, line, HostKeys.sha256Fingerprint(publicBlob))
    }

    /** Parse a private key (OpenSSH, PEM, PKCS#8 or PuTTY) to show its type and fingerprint before saving it. */
    fun inspect(privateKey: String, passphrase: CharArray?): ImportedKeyInfo {
        val format = KeyProviderUtil.detectKeyFileFormat(StringReader(privateKey), false)
        require(format != KeyFormat.Unknown) { "Not a recognised private key file" }
        val client = SSHClient(DefaultConfig())
        val provider: KeyProvider = client.loadKeys(privateKey, null, passphrase?.let { PasswordUtils.createOneOff(it.copyOf()) })
        val public = provider.public
        val wire = HostKeys.wireBytes(public)
        val type = provider.type.toString()
        return ImportedKeyInfo(type, "$type ${Base64.getEncoder().encodeToString(wire)}", HostKeys.sha256Fingerprint(wire), privateKey.contains("ENCRYPTED") || isEncryptedOpenSsh(privateKey))
    }

    private fun isEncryptedOpenSsh(text: String): Boolean {
        if (!text.contains("BEGIN OPENSSH PRIVATE KEY")) return false
        val body = text.lineSequence().filterNot { it.startsWith("-----") }.joinToString("").trim()
        val blob = runCatching { Base64.getMimeDecoder().decode(body) }.getOrNull() ?: return false
        val buf = Buffer.PlainBuffer(blob)
        val magic = ByteArray(15).also { buf.readRawBytes(it) } // "openssh-key-v1\0"
        if (String(magic, Charsets.US_ASCII) != "openssh-key-v1\u0000") return false
        return buf.readString() != "none"
    }

    private fun pem(type: String, der: ByteArray): String {
        val b64 = Base64.getMimeEncoder(70, "\n".toByteArray()).encodeToString(der)
        return "-----BEGIN $type-----\n$b64\n-----END $type-----\n"
    }
}
