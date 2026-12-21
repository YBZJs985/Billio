package com.foldledger.app.core.data.backup

import android.graphics.BitmapFactory
import com.foldledger.app.core.data.lifecycle.ItemCategory
import com.foldledger.app.core.data.lifecycle.ItemCost
import com.foldledger.app.core.data.lifecycle.ItemEnd
import com.foldledger.app.core.data.lifecycle.LIFECYCLE_PHOTO_LIMIT
import com.foldledger.app.core.data.lifecycle.LIFECYCLE_PHOTO_TOTAL_LIMIT
import com.foldledger.app.core.database.entity.LifecycleItemEntity
import com.foldledger.app.core.database.entity.LifecycleLinkEntity
import com.foldledger.app.core.database.entity.LifecyclePhotoEntity
import kotlinx.serialization.Serializable
import java.time.LocalDate
import java.util.Base64

@Serializable
internal data class LifecycleBackup(
    val items: List<LifecycleItemEntity> = emptyList(),
    val links: List<LifecycleLinkEntity> = emptyList(),
    val photos: List<BackupCustomImageRecord> = emptyList()
) {
    fun validate(): List<LifecyclePhotoEntity> {
        val ids = items.map { it.id }.toSet()
        require(ids.size == items.size)
        require(items.all { it.id.isNotBlank() && it.name.isNotBlank() && it.name.length <= 60 && it.icon.isNotBlank() &&
            ItemCategory.entries.any { category -> category.key == it.category } && validDay(it.acquiredDay) &&
            (it.importCostMinor == null || it.importCostMinor >= 0) &&
            (it.importSaleMinor == null || it.importSaleMinor >= 0 && it.endKind == ItemEnd.SALE.key) &&
            (it.endDay == null) == (it.endKind == null) && (it.endDay == null || validDay(it.endDay) && it.endDay >= it.acquiredDay) &&
            (it.endKind == null || ItemEnd.entries.any { end -> end.key == it.endKind }) && (!it.noProceeds || it.endKind == ItemEnd.SALE.key) })
        require(links.map { it.id }.toSet().size == links.size && links.map { it.itemId to it.billId }.toSet().size == links.size)
        require(links.all { it.id.isNotBlank() && it.itemId in ids && it.billId > 0 && it.amountMinor > 0 && ItemCost.entries.any { kind -> kind.key == it.kind } })
        require(photos.map { it.imageId }.toSet().size == photos.size)
        var total = 0L
        return photos.map { photo ->
            require(photo.imageId in ids && photo.base64Data.length <= (LIFECYCLE_PHOTO_LIMIT + 2) / 3 * 4)
            val bytes = Base64.getDecoder().decode(photo.base64Data)
            total += bytes.size
            require(bytes.size in 1..LIFECYCLE_PHOTO_LIMIT && total <= LIFECYCLE_PHOTO_TOTAL_LIMIT)
            val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
            require(size.outWidth in 1..640 && size.outHeight in 1..640 && size.outMimeType in setOf("image/jpeg", "image/png"))
            LifecyclePhotoEntity(photo.imageId, bytes)
        }
    }

    private fun validDay(day: Long) = day in LocalDate.of(1900, 1, 1).toEpochDay()..LocalDate.of(2200, 12, 31).toEpochDay()

    companion object { const val KEY = "lifecycle_m71" }
}
