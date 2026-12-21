package com.foldledger.app.core.data

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.LifecycleItemEntity
import com.foldledger.app.core.database.entity.LifecycleLinkEntity
import com.foldledger.app.core.database.entity.LifecyclePhotoEntity
import com.foldledger.app.core.data.lifecycle.ItemCost
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class PurchasePhotoTest {
    @Test fun rejectsAmbiguousSplitStaleIdentityAndAccessoryImages() = runTest {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(),
            FoldLedgerDatabase::class.java).build()
        try {
            val dao = db.lifecycleDao()
            val item = LifecycleItemEntity("item", "A", "购物", "shopping", 0, false)
            val link = LifecycleLinkEntity("link", item.id, 5, 100, ItemCost.PURCHASE.key, 900)
            val bytes = byteArrayOf(1, 2, 3)
            dao.saveItem(item)
            dao.savePhoto(LifecyclePhotoEntity(item.id, bytes))
            dao.saveLink(link)
            assertArrayEquals(bytes, dao.purchasePhoto(5, 100, 900).first()?.image)
            assertNull(dao.purchasePhoto(5, 101, 900).first())
            assertNull(dao.purchasePhoto(5, 100, 899).first())
            dao.saveLink(link.copy(kind = ItemCost.ACCESSORY.key))
            assertNull(dao.purchasePhoto(5, 100, 900).first())
            dao.saveLink(link)
            dao.saveItem(item.copy(id = "other"))
            dao.saveLink(link.copy(id = "split", itemId = "other"))
            assertNull(dao.purchasePhoto(5, 100, 900).first())
        } finally {
            db.close()
        }
    }
}
