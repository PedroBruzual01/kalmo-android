package app.finanzas.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import app.finanzas.AppContainer
import app.finanzas.FinanzasApp
import kotlinx.coroutines.flow.first
import java.security.KeyStore
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * La contraseña de la copia se guarda cifrada con una clave del Keystore del móvil, para que la copia
 * semanal funcione sola. Si se pierde el móvil, esa clave se pierde con él: por eso el usuario debe recordar la contraseña.
 */
object BackupPassword {
    private const val ALIAS = "finanzas_backup_password"

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build(),
        )
        return gen.generateKey()
    }

    fun seal(password: String): String {
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        return Base64.encodeToString(c.iv + c.doFinal(password.toByteArray()), Base64.NO_WRAP)
    }

    fun open(sealed: String): String {
        val raw = Base64.decode(sealed, Base64.NO_WRAP)
        val c = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, raw, 0, 12)) }
        return String(c.doFinal(raw, 12, raw.size - 12))
    }
}

/** Nombre de los archivos de copia; se conservan las 8 últimas. */
private const val PREFIX = "finanzas-"
private const val SUFFIX = ".fnz"
private const val KEEP = 8

/** Escribe una copia cifrada en la carpeta elegida (p. ej. de Google Drive). Devuelve el nombre del archivo. */
suspend fun AppContainer.writeBackup(): String {
    val folder = settings.backupFolderUri.first() ?: error("Elige primero una carpeta para la copia")
    val sealed = settings.backupPasswordEncrypted.first() ?: error("Elige primero una contraseña para la copia")
    val blob = BackupCrypto.encrypt(BackupManager(db).exportJson(), BackupPassword.open(sealed).toCharArray())
    val tree = Uri.parse(folder)
    val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    val name = "$PREFIX${LocalDate.now()}$SUFFIX"
    val resolver = context.contentResolver
    val doc = DocumentsContract.createDocument(resolver, parent, "application/octet-stream", name) ?: error("No se pudo crear el archivo")
    resolver.openOutputStream(doc)!!.use { it.write(blob) }
    pruneOldBackups(tree)
    return name
}

private fun AppContainer.pruneOldBackups(tree: Uri) {
    val resolver = context.contentResolver
    val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
    val found = mutableListOf<Pair<String, String>>() // (nombre, id)
    resolver.query(children, arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_DOCUMENT_ID), null, null, null)?.use { cur ->
        while (cur.moveToNext()) {
            val n = cur.getString(0)
            if (n.startsWith(PREFIX) && n.endsWith(SUFFIX)) found += n to cur.getString(1)
        }
    }
    found.sortedByDescending { it.first }.drop(KEEP).forEach { (_, id) ->
        runCatching { DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, id)) }
    }
}

/** Restaura desde un archivo de copia. Lanza WrongPasswordException si la contraseña no es la buena. */
suspend fun AppContainer.restoreBackup(file: Uri, password: String) {
    val blob = context.contentResolver.openInputStream(file)!!.use { it.readBytes() }
    BackupManager(db).importJson(BackupCrypto.decrypt(blob, password.toCharArray()))
}

class BackupWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as FinanzasApp).container
        if (container.settings.backupFolderUri.first() == null || container.settings.backupPasswordEncrypted.first() == null) return Result.success()
        return runCatching { container.writeBackup() }.fold({ Result.success() }, { Result.retry() })
    }

    companion object {
        fun schedule(context: Context) {
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                "weekly_backup", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<BackupWorker>(7, TimeUnit.DAYS).build(),
            )
        }
    }
}
