package com.foldledger.app.core.data.backup

import java.io.File
import java.nio.file.Files

/** App-private snapshots taken just before replacing a ledger. Never expose incomplete writes. */
internal object SafetyBackups {
    private val snapshotName = Regex("safety_before_restore_([0-9]{1,19})[.]flbak")

    data class Entry(val file: File, val createdAt: Long, val bytes: Long)

    fun list(directory: File): List<Entry> =
        directory.listFiles().orEmpty().mapNotNull { file ->
            val instant = snapshotName.matchEntire(file.name)?.groupValues?.get(1)?.toLongOrNull()
            if (instant == null || !file.isFile || Files.isSymbolicLink(file.toPath())) null
            else Entry(file, instant, file.length())
        }.sortedByDescending { it.createdAt }

    fun read(file: File): ByteArray {
        require(snapshotName.matches(file.name) && file.isFile && !Files.isSymbolicLink(file.toPath())) {
            "找不到这份恢复前副本"
        }
        require(file.length() in 1L..BackupRestoreRepository.MAX_BACKUP_BYTES) { "副本大小异常" }
        return file.readBytes()
    }

    fun write(directory: File, bytes: ByteArray): File {
        require(bytes.size.toLong() in 1L..BackupRestoreRepository.MAX_BACKUP_BYTES) { "副本大小异常" }
        require(directory.isDirectory || directory.mkdirs()) { "无法创建恢复前副本目录" }
        val temp = File.createTempFile("snapshot-", ".tmp", directory)
        try {
            temp.outputStream().use { out ->
                out.write(bytes)
                out.fd.sync()
            }
            check(temp.length() == bytes.size.toLong()) { "恢复前副本未完整写入" }
            var timestamp = System.currentTimeMillis()
            var target: File
            do {
                target = File(directory, "safety_before_restore_${timestamp++}.flbak")
            } while (target.exists())
            Files.move(temp.toPath(), target.toPath())
            return target
        } finally {
            if (temp.exists()) temp.delete()
        }
    }
}
