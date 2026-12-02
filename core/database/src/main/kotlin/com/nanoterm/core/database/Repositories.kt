package com.nanoterm.core.database

import com.nanoterm.core.model.AuthMethod
import com.nanoterm.core.model.ServerProfile
import com.nanoterm.core.security.SecretCipher
import com.nanoterm.ssh.KnownHostKey
import com.nanoterm.ssh.KnownHostStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

fun ServerEntity.toModel() = ServerProfile(
    id = id, name = name, host = host, port = port, username = username,
    authMethod = runCatching { AuthMethod.valueOf(authMethod) }.getOrDefault(AuthMethod.PASSWORD),
    passwordSecretId = passwordSecretId, keyId = keyId, defaultDirectory = defaultDirectory,
    connectTimeoutSeconds = connectTimeoutSeconds, keepAliveSeconds = keepAliveSeconds,
    useTmux = useTmux, tmuxSessionName = tmuxSessionName, notes = notes,
)

fun ServerProfile.toEntity(createdAt: Long = System.currentTimeMillis(), lastConnectedAt: Long? = null) = ServerEntity(
    id = id, name = name.trim(), host = host.trim(), port = port, username = username.trim(),
    authMethod = authMethod.name, passwordSecretId = passwordSecretId, keyId = keyId,
    defaultDirectory = defaultDirectory?.takeIf { it.isNotBlank() }, connectTimeoutSeconds = connectTimeoutSeconds,
    keepAliveSeconds = keepAliveSeconds, useTmux = useTmux, tmuxSessionName = tmuxSessionName, notes = notes,
    createdAt = createdAt, lastConnectedAt = lastConnectedAt,
)

/** Encrypts secrets with the Keystore before they reach the database. Plaintext is never persisted. */
class SecretStore(private val dao: SecretDao, private val cipher: SecretCipher) {
    suspend fun put(value: CharArray, id: String = UUID.randomUUID().toString()): String {
        dao.upsert(SecretEntity(id, cipher.encryptChars(value)))
        return id
    }

    suspend fun putBytes(value: ByteArray, id: String = UUID.randomUUID().toString()): String {
        dao.upsert(SecretEntity(id, cipher.encrypt(value)))
        return id
    }

    /** Caller must wipe the returned array after use. */
    suspend fun get(id: String): CharArray? = dao.get(id)?.let { cipher.decryptChars(it.ciphertext) }

    suspend fun getBytes(id: String): ByteArray? = dao.get(id)?.let { cipher.decrypt(it.ciphertext) }

    suspend fun delete(id: String) = dao.delete(id)
}

class ServerRepository(private val db: NanoTermDatabase, private val secrets: SecretStore) {
    val servers: Flow<List<ServerProfile>> = db.servers().observeAll().map { list -> list.map { it.toModel() } }

    suspend fun get(id: Long): ServerProfile? = db.servers().get(id)?.toModel()

    /**
     * Save a profile. [newPassword]: null keeps the existing saved password, an empty array removes it
     * (the user will be asked on connect), otherwise it replaces it.
     */
    suspend fun save(profile: ServerProfile, newPassword: CharArray?): Long {
        val existing = if (profile.id != 0L) db.servers().get(profile.id) else null
        var secretId = existing?.passwordSecretId
        if (profile.authMethod != AuthMethod.PASSWORD || (newPassword != null && newPassword.isEmpty())) {
            secretId?.let { secrets.delete(it) }
            secretId = null
        } else if (newPassword != null) {
            secretId = secrets.put(newPassword, secretId ?: UUID.randomUUID().toString())
        }
        val entity = profile.copy(passwordSecretId = secretId)
            .toEntity(existing?.createdAt ?: System.currentTimeMillis(), existing?.lastConnectedAt)
        return if (existing == null) db.servers().insert(entity.copy(id = 0)) else { db.servers().update(entity); entity.id }
    }

    suspend fun delete(id: Long) {
        val e = db.servers().get(id) ?: return
        e.passwordSecretId?.let { secrets.delete(it) }
        db.servers().delete(e)
    }

    suspend fun markConnected(id: Long) = db.servers().markConnected(id, System.currentTimeMillis())
}

/** Room-backed host key store used by the SSH engine's strict verifier. */
class RoomKnownHostStore(private val dao: KnownHostDao) : KnownHostStore {
    override fun find(host: String, port: Int): List<KnownHostKey> = dao.findBlocking(host, port).map {
        KnownHostKey(it.host, it.port, it.keyType, it.publicKeyBase64, it.fingerprint, it.addedAt)
    }

    override fun add(key: KnownHostKey) {
        dao.insertBlocking(KnownHostEntity(host = key.host, port = key.port, keyType = key.keyType, publicKeyBase64 = key.publicKeyBase64, fingerprint = key.fingerprintSha256, addedAt = key.addedAtMillis))
    }
}
