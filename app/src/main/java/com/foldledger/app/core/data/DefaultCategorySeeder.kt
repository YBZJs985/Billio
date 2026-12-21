package com.foldledger.app.core.data

import androidx.room.withTransaction
import com.foldledger.app.core.database.FoldLedgerDatabase
import com.foldledger.app.core.database.entity.CategoryEntity
import com.foldledger.app.core.model.TransactionType
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

private data class DefaultPrimarySeed(
    val type: TransactionType,
    val name: String,
    val iconKey: String,
    val colorToken: String,
    val subCategories: List<Pair<String, String>>
)

/**
 * 幂等默认分类种子器：
 * - 全部 icon_key 与已验收的 61 枚正式 3D WebP 图标对齐。
 * - 在单事务 + Mutex 下执行，确保并发或重复调用绝不重复写入。
 */
object DefaultCategorySeeder {

    private val seedMutex = Mutex()

    private val defaultSeeds: List<DefaultPrimarySeed> = listOf(
        // 支出默认一/二级分类
        DefaultPrimarySeed(
            type = TransactionType.EXPENSE,
            name = "餐饮",
            iconKey = "dining",
            colorToken = "amber",
            subCategories = listOf(
                "外卖" to "takeout",
                "正餐" to "meal",
                "饮品" to "drink",
                "零食" to "snack",
                "买菜" to "grocery"
            )
        ),
        DefaultPrimarySeed(
            type = TransactionType.EXPENSE,
            name = "饮品",
            iconKey = "coffee",
            colorToken = "brown",
            subCategories = listOf(
                "咖啡" to "coffee",
                "拿铁" to "latte",
                "手冲" to "pour_over",
                "茶饮" to "tea",
                "气泡水" to "sparkling"
            )
        ),
        DefaultPrimarySeed(
            type = TransactionType.EXPENSE,
            name = "交通",
            iconKey = "transport",
            colorToken = "blue",
            subCategories = listOf(
                "地铁" to "subway",
                "打车" to "taxi",
                "停车" to "parking",
                "加油" to "fuel",
                "高铁" to "train"
            )
        ),
        DefaultPrimarySeed(
            type = TransactionType.EXPENSE,
            name = "购物",
            iconKey = "shopping",
            colorToken = "rose",
            subCategories = listOf(
                "服饰" to "apparel",
                "数码" to "digital",
                "家居" to "furniture",
                "护肤" to "beauty"
            )
        ),
        DefaultPrimarySeed(
            type = TransactionType.EXPENSE,
            name = "日用",
            iconKey = "daily",
            colorToken = "teal",
            subCategories = listOf(
                "超市" to "supermarket",
                "洗护" to "toiletries",
                "清洁" to "cleaning",
                "快递" to "parcel"
            )
        ),
        DefaultPrimarySeed(
            type = TransactionType.EXPENSE,
            name = "居住",
            iconKey = "home",
            colorToken = "slate",
            subCategories = listOf(
                "房租" to "rent",
                "水电" to "utilities",
                "物业" to "property",
                "宽带" to "broadband"
            )
        ),
        DefaultPrimarySeed(
            type = TransactionType.EXPENSE,
            name = "娱乐",
            iconKey = "entertainment",
            colorToken = "violet",
            subCategories = listOf(
                "电影" to "movie",
                "演出" to "concert",
                "会员" to "membership",
                "游戏" to "game"
            )
        ),
        DefaultPrimarySeed(
            type = TransactionType.EXPENSE,
            name = "医疗",
            iconKey = "medical",
            colorToken = "red",
            subCategories = listOf(
                "买药" to "pharmacy",
                "门诊" to "clinic",
                "体检" to "checkup"
            )
        ),
        DefaultPrimarySeed(
            type = TransactionType.EXPENSE,
            name = "学习",
            iconKey = "study",
            colorToken = "indigo",
            subCategories = listOf(
                "书籍" to "book",
                "课程" to "course",
                "软件" to "software"
            )
        ),
        DefaultPrimarySeed(
            type = TransactionType.EXPENSE,
            name = "其他",
            iconKey = "other",
            colorToken = "gray",
            subCategories = listOf(
                "礼物" to "gift"
            )
        ),
        // 收入默认一/二级分类
        DefaultPrimarySeed(
            type = TransactionType.INCOME,
            name = "工资",
            iconKey = "salary",
            colorToken = "emerald",
            subCategories = listOf(
                "奖金" to "bonus",
                "补贴" to "allowance"
            )
        ),
        DefaultPrimarySeed(
            type = TransactionType.INCOME,
            name = "理财",
            iconKey = "finance",
            colorToken = "emerald",
            subCategories = listOf(
                "基金" to "fund",
                "利息" to "interest",
                "分红" to "dividend"
            )
        ),
        DefaultPrimarySeed(
            type = TransactionType.INCOME,
            name = "其他",
            iconKey = "other",
            colorToken = "gray",
            subCategories = listOf(
                "报销" to "reimburse",
                "退款" to "refund",
                "二手" to "secondhand"
            )
        )
    )

    suspend fun ensureSeeded(
        database: FoldLedgerDatabase,
        nowProvider: () -> Long = System::currentTimeMillis
    ) {
        val categoryDao = database.categoryDao()
        if (categoryDao.countActive() > 0) return

        seedMutex.withLock {
            database.withTransaction {
                if (categoryDao.countActive() > 0) return@withTransaction
                val now = nowProvider()
                val typeOrderCounters = mutableMapOf(
                    TransactionType.EXPENSE to 1,
                    TransactionType.INCOME to 1
                )

                defaultSeeds.forEach { seed ->
                    val primarySort = typeOrderCounters.getValue(seed.type)
                    typeOrderCounters[seed.type] = primarySort + 1
                    val primaryId = categoryDao.insert(
                        CategoryEntity(
                            parentId = null,
                            type = seed.type,
                            name = seed.name,
                            iconKey = seed.iconKey,
                            colorToken = seed.colorToken,
                            sortOrder = primarySort,
                            isArchived = false,
                            isSystemDefault = true,
                            createdAtEpochMs = now,
                            updatedAtEpochMs = now
                        )
                    )

                    if (seed.subCategories.isNotEmpty()) {
                        val children = seed.subCategories.mapIndexed { idx, (subName, subIcon) ->
                            CategoryEntity(
                                parentId = primaryId,
                                type = seed.type,
                                name = subName,
                                iconKey = subIcon,
                                colorToken = seed.colorToken,
                                sortOrder = idx + 1,
                                isArchived = false,
                                isSystemDefault = true,
                                createdAtEpochMs = now,
                                updatedAtEpochMs = now
                            )
                        }
                        categoryDao.insertAll(children)
                    }
                }
            }
        }
    }
}
