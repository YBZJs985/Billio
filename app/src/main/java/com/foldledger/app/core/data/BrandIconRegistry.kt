package com.foldledger.app.core.data

import androidx.annotation.DrawableRes
import com.foldledger.app.R

/** Offline brand marks. Asset provenance in docs/BRAND_LOGO_SOURCES.md. Stable keys, independent of the category catalog. */
object BrandIconRegistry {
    data class Brand(val key: String, val name: String, val group: String,
                     @param:DrawableRes val drawable: Int, val keywords: List<String>) {
        val icon = DisplayIcon("BRAND", key)
        fun matches(query: String) = (keywords + group).any { TransactionIconMatcher.normalize(it).contains(query) }
    }

    val brands = listOf(
        Brand("mcdonalds", "麦当劳", "快餐", R.drawable.badge_mcdonalds, listOf("麦当劳", "麦麦", "M记", "金拱门", "McDonald", "麦记", "麦当勞")),
        Brand("kfc", "肯德基", "快餐", R.drawable.badge_kfc, listOf("肯德基", "KFC", "开封菜", "KPro")),
        Brand("burgerking", "汉堡王", "快餐", R.drawable.badge_burgerking, listOf("汉堡王", "BurgerKing")),
        Brand("tastien", "塔斯汀", "快餐", R.drawable.badge_tastien, listOf("塔斯汀", "Tastien")),
        Brand("pizzahut", "必胜客", "快餐", R.drawable.badge_pizzahut, listOf("必胜客", "PizzaHut")),
        Brand("saizeriya", "萨莉亚", "快餐", R.drawable.badge_saizeriya, listOf("萨莉亚", "Saizeriya", "萨利亚")),
        Brand("dominos", "达美乐", "快餐", R.drawable.badge_dominos, listOf("达美乐", "Domino")),
        Brand("subway", "赛百味", "快餐", R.drawable.badge_subway, listOf("赛百味", "Subway")),
        Brand("wallace", "华莱士", "快餐", R.drawable.badge_wallace, listOf("华莱士", "Wallace")),
        Brand("starbucks", "星巴克", "咖啡茶饮", R.drawable.badge_starbucks, listOf("星巴克", "Starbucks")),
        Brand("luckin", "瑞幸咖啡", "咖啡茶饮", R.drawable.badge_luckin, listOf("瑞幸咖啡", "瑞幸", "Luckin", "小蓝杯")),
        Brand("cotti", "库迪咖啡", "咖啡茶饮", R.drawable.badge_cotti, listOf("库迪咖啡", "库迪", "Cotti")),
        Brand("manner", "Manner", "咖啡茶饮", R.drawable.badge_manner, listOf("Manner", "MannerCoffee")),
        Brand("chagee", "霸王茶姬", "咖啡茶饮", R.drawable.badge_chagee, listOf("霸王茶姬", "Chagee")),
        Brand("mixue", "蜜雪冰城", "咖啡茶饮", R.drawable.badge_mixue, listOf("蜜雪冰城", "蜜雪", "Mixue")),
        Brand("heytea", "喜茶", "咖啡茶饮", R.drawable.badge_heytea, listOf("喜茶", "HEYTEA")),
        Brand("nayuki", "奈雪的茶", "咖啡茶饮", R.drawable.badge_nayuki, listOf("奈雪的茶", "奈雪", "Nayuki")),
        Brand("chabaidao", "茶百道", "咖啡茶饮", R.drawable.badge_chabaidao, listOf("茶百道", "Chabaidao")),
        Brand("goodme", "古茗", "咖啡茶饮", R.drawable.badge_goodme, listOf("古茗", "GoodMe")),
        Brand("yidiandian", "一点点", "咖啡茶饮", R.drawable.badge_yidiandian, listOf("一点点", "1点点")),
        Brand("auntea", "沪上阿姨", "咖啡茶饮", R.drawable.badge_auntea, listOf("沪上阿姨", "Auntea")),
        Brand("haidilao", "海底捞", "正餐外卖", R.drawable.badge_haidilao, listOf("海底捞", "Haidilao")),
        Brand("laoxiangji", "老乡鸡", "正餐外卖", R.drawable.badge_laoxiangji, listOf("老乡鸡", "Laoxiangji")),
        Brand("yuanji", "袁记云饺", "正餐外卖", R.drawable.badge_yuanji, listOf("袁记云饺", "袁记")),
        Brand("micun", "米村拌饭", "正餐外卖", R.drawable.badge_micun, listOf("米村拌饭", "米村")),
        Brand("shaxian", "沙县小吃", "正餐外卖", R.drawable.badge_shaxian, listOf("沙县小吃", "沙县")),
        Brand("meituan", "美团外卖", "正餐外卖", R.drawable.badge_meituan, listOf("美团外卖", "MeituanWaimai")),
        Brand("eleme", "饿了么", "正餐外卖", R.drawable.badge_eleme, listOf("饿了么", "Eleme")),
        Brand("ruyi", "如意馄饨", "正餐外卖", R.drawable.badge_ruyi, listOf("如意馄饨", "如意馄飩")),
        Brand("yonghe", "永和大王", "正餐外卖", R.drawable.badge_yonghe, listOf("永和大王", "YongheKing")),
        Brand("zhengxin", "正新鸡排", "正餐外卖", R.drawable.badge_zhengxin, listOf("正新鸡排")),
        Brand("xiaoyang", "小杨生煎", "正餐外卖", R.drawable.badge_xiaoyang, listOf("小杨生煎", "YangsDumpling")),
        Brand("niuyue", "牛约堡", "正餐外卖", R.drawable.badge_niuyue, listOf("牛约堡")),
        Brand("xinbailu", "新白鹿", "正餐外卖", R.drawable.badge_xinbailu, listOf("新白鹿")),
        Brand("waipo", "外婆家", "正餐外卖", R.drawable.badge_waipo, listOf("外婆家", "GrandmasHome")),
        Brand("laoniangjiu", "老娘舅", "正餐外卖", R.drawable.badge_laoniangjiu, listOf("老娘舅")),
        Brand("mengzi", "蒙自源", "正餐外卖", R.drawable.badge_mengzi, listOf("蒙自源")),
        Brand("seven", "7-11", "便利店", R.drawable.badge_seven, listOf("7-11", "7Eleven", "SevenEleven")),
        Brand("familymart", "全家", "便利店", R.drawable.badge_familymart, listOf("全家", "FamilyMart")),
        Brand("lawson", "罗森", "便利店", R.drawable.badge_lawson, listOf("罗森", "Lawson")),
        Brand("meiyijia", "美宜佳", "便利店", R.drawable.badge_meiyijia, listOf("美宜佳", "Meiyijia")),
    )
    val byKey = brands.associateBy { it.key }
    internal val aliases = brands.flatMap { brand ->
        brand.keywords.map { TransactionIconMatcher.normalize(it) to brand }
    }.sortedByDescending { it.first.length }
}
