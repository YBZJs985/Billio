package com.foldledger.app.core.database

import androidx.room.TypeConverter
import com.foldledger.app.core.model.ImportBatchStatus
import com.foldledger.app.core.model.PendingAutoRecordStatus
import com.foldledger.app.core.model.TransactionSource
import com.foldledger.app.core.model.TransactionType

/**
 * Room 数据库枚举转换器，使用稳定字符串名称而非 ordinal 索引，避免后续枚举扩容破坏历史数据。
 */
class Converters {

    @TypeConverter
    fun fromTransactionType(value: TransactionType): String = value.name

    @TypeConverter
    fun toTransactionType(value: String): TransactionType = TransactionType.valueOf(value)

    @TypeConverter
    fun fromTransactionSource(value: TransactionSource): String = value.name

    @TypeConverter
    fun toTransactionSource(value: String): TransactionSource = TransactionSource.valueOf(value)

    @TypeConverter
    fun fromPendingAutoRecordStatus(value: PendingAutoRecordStatus): String = value.name

    @TypeConverter
    fun toPendingAutoRecordStatus(value: String): PendingAutoRecordStatus =
        PendingAutoRecordStatus.valueOf(value)

    @TypeConverter
    fun fromImportBatchStatus(value: ImportBatchStatus): String = value.name

    @TypeConverter
    fun toImportBatchStatus(value: String): ImportBatchStatus = ImportBatchStatus.valueOf(value)
}
