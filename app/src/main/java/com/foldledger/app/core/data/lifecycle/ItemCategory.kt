package com.foldledger.app.core.data.lifecycle

internal enum class ItemCategory(
    val key: String, val label: String, val icon: String, val group: String, val aliases: String = ""
) {
    DIGITAL("digital", "数码产品", "digital", "数码影音", "电子产品 电子设备 数码设备 gadget"),
    HEADPHONES("headphones", "耳机", "earbuds", "数码影音", "耳麦 蓝牙耳机 蓝牙 头戴 入耳 降噪 无线 有线 airpods earphones headphones headset tws"),
    PHONE("phone", "手机", "foldable_phone", "数码影音", "折叠屏 iphone 安卓 fold"),
    COMPUTER("computer", "电脑", "laptop", "数码影音", "笔记本 台式机 macbook pc 主机"),
    TABLET("tablet", "平板", "tablet", "数码影音", "ipad"),
    SOUND_CARD("sound_card", "声卡", "obj_975460252c1f90c4", "数码影音", "音频接口 dac 解码器 耳放"),
    SPEAKER("speaker", "音箱", "obj_25e0e7e005ddc3f1", "数码影音", "音响 蓝牙音箱"),
    MIC("mic", "麦克风", "obj_e25251662e537989", "数码影音", "话筒 收音"),
    WEARABLE("wearable", "智能穿戴", "smartwatch", "数码影音", "手环 智能手表 watch"),
    READER("reader", "电子阅读器", "ebook_reader", "数码影音", "kindle 墨水屏"),
    CONSOLE("console", "游戏机", "console", "数码影音", "掌机 switch xbox ps5"),
    VR("vr", "VR眼镜", "vr_headset", "数码影音", "头显"),
    ACCESSORY("accessory", "数码配件", "cable", "电脑配件", "转接头 数据线 扩展坞"),
    MONITOR("monitor", "显示器", "monitor", "电脑配件", "屏幕"),
    KEYBOARD("keyboard", "键盘", "keyboard", "电脑配件", "机械键盘"),
    MOUSE("mouse", "鼠标", "mouse", "电脑配件"),
    DRIVE("drive", "存储设备", "hard_drive", "电脑配件", "硬盘 固态 u盘 nas 存储卡"),
    GPU("gpu", "显卡", "gpu", "电脑配件"),
    CPU("cpu", "处理器", "cpu", "电脑配件"),
    PARTS("parts", "电脑硬件", "desktop", "电脑配件", "内存 主板 机箱 电源"),
    ROUTER("router", "网络设备", "router", "电脑配件", "路由器 交换机"),
    POWER("power", "移动电源", "power_bank", "电脑配件", "充电宝"),
    CHARGER("charger", "充电器", "charger", "电脑配件", "充电头"),
    PRINTER("printer", "打印机", "printer_device", "电脑配件"),
    CAMERA("camera", "摄影器材", "photo_camera", "摄影", "相机 微单 单反"),
    LENS("lens", "镜头", "camera_lens", "摄影"),
    VIDEO("video", "摄像机", "cinema_camera", "摄影", "摄影机"),
    DRONE("drone", "无人机", "drone", "摄影", "航拍"),
    ACTION("action", "运动相机", "action_camera", "摄影", "gopro"),
    GIMBAL("gimbal", "稳定器", "gimbal", "摄影", "云台"),
    LIGHT("light", "灯光", "video_light", "摄影", "闪光灯 补光灯"),
    RECORDER("recorder", "录音设备", "audio_recorder", "摄影", "录音机"),
    CAM_PARTS("cam_parts", "摄影配件", "camera_bag", "摄影", "三脚架 摄影包"),
    APPLIANCE("appliance", "家电", "home", "家电", "家用电器"),
    TV("tv", "电视", "obj_b2706da2a99f2dec", "家电"),
    PROJECTOR("projector", "投影仪", "obj_889e6e0aec09e2ce", "家电"),
    FRIDGE("fridge", "冰箱", "obj_68b3bf5477a076ee", "家电"),
    WASHER("washer", "洗衣机", "washer", "家电"),
    AC("ac", "空调", "obj_60712a926a666b84", "家电"),
    FAN("fan", "风扇", "obj_1385526fb4aca1e5", "家电"),
    VACUUM("vacuum", "清洁电器", "robot_vacuum", "家电", "扫地机 吸尘器"),
    KITCHEN("kitchen", "厨房电器", "rice_cooker", "家电", "电饭煲 烤箱 微波炉"),
    PURIFIER("purifier", "空气净化器", "air_purifier", "家电"),
    SMART("smart", "智能家居", "obj_7a2ab6f0ea2b11da", "家电", "门锁 监控"),
    FURNITURE("furniture", "家具", "furniture", "家具家居"),
    CHAIR("chair", "椅子", "chair", "家具家居", "办公椅 人体工学椅"),
    DESK("desk", "桌子", "desk", "家具家居", "书桌 餐桌"),
    SOFA("sofa", "沙发", "obj_0cac09d499d8cee6", "家具家居"),
    BED("bed", "床品", "obj_e63864ed05b17a95", "家具家居", "床垫"),
    LAMP("lamp", "灯具", "desk_lamp", "家具家居", "台灯"),
    STORAGE("storage", "收纳", "obj_39f6e77a1cd11606", "家具家居", "柜子 衣柜 书架"),
    TOOLS("tools", "工具", "obj_8225f2cb0538c5b8", "家具家居", "电钻"),
    COOK("cook", "厨具餐具", "dining_ware", "家具家居", "锅 碗"),
    HOME_GOODS("home_goods", "日用品", "obj_6675233d4cfcd4c5", "家具家居", "生活用品"),
    PROPERTY("property", "房产", "obj_60765eea9c69b429", "家具家居", "房屋 住宅 公寓"),
    TRANSPORT("transport", "交通工具", "obj_28f06c491e1b8813", "交通出行"),
    CAR("car", "汽车", "a10_purchase", "交通出行", "轿车 suv"),
    MOTOR("motor", "摩托车", "obj_2dbb7a1cfb3e3e75", "交通出行"),
    BIKE("bike", "自行车", "obj_4ac4707fddda0ef0", "交通出行", "单车 公路车"),
    EBIKE("ebike", "电动车", "electric_bike", "交通出行", "电动自行车"),
    VEHICLE_PARTS("vehicle_parts", "车载用品", "motor_helmet", "交通出行", "头盔 行车记录仪"),
    CLOTHES("clothes", "服装", "obj_643516a3aec1b1ee", "穿搭箱包", "衣服 裤子 上衣 外套"),
    SHOES("shoes", "鞋靴", "obj_084b5a36203f203a", "穿搭箱包", "鞋子 运动鞋"),
    HAT("hat", "帽子", "obj_3be5566b30976014", "穿搭箱包"),
    GLASSES("glasses", "眼镜", "eyeglasses", "穿搭箱包", "墨镜"),
    WATCH("watch", "手表", "obj_a6f1b8752c24e17e", "穿搭箱包", "腕表"),
    JEWEL("jewel", "珠宝首饰", "obj_7aa361a699b31fe7", "穿搭箱包", "项链 饰品"),
    BAG("bag", "箱包", "handbag", "穿搭箱包", "皮包 手提包"),
    BACKPACK("backpack", "背包", "backpack", "穿搭箱包", "双肩包 书包"),
    SUITCASE("suitcase", "行李箱", "obj_8e6ca503ff30d7e4", "穿搭箱包", "拉杆箱"),
    WALLET("wallet", "钱包", "obj_e0f4985d2f8dbbfd", "穿搭箱包"),
    CARE("care", "个人护理", "electric_toothbrush", "个护美妆", "电动牙刷"),
    BEAUTY("beauty", "美妆护肤", "beauty", "个护美妆", "化妆品 护肤品"),
    PERFUME("perfume", "香水", "obj_27a152cf0ff5b993", "个护美妆"),
    DRYER("dryer", "吹风机", "hair_dryer", "个护美妆"),
    RAZOR("razor", "剃须刀", "obj_554eb158155ff3c0", "个护美妆"),
    HEALTH("health", "健康用品", "hearing_aid", "个护美妆", "医疗设备"),
    SPORT("sport", "运动用品", "sports", "运动户外", "体育用品 球拍"),
    GYM("gym", "健身器材", "gym_weights", "运动户外", "哑铃"),
    OUTDOOR("outdoor", "户外装备", "camping", "运动户外", "登山"),
    CAMP("camp", "露营", "camping", "运动户外", "帐篷"),
    FISH("fish", "钓具", "obj_bbb5bdbe3bd8c2fb", "运动户外", "鱼竿"),
    SKATING("skating", "滑板", "obj_660c98e8756fc72b", "运动户外"),
    BALL("ball", "球类", "obj_0c02074e63beee51", "运动户外", "羽毛球 足球 网球"),
    INSTRUMENT("instrument", "乐器", "obj_c675eeb1db0c1d25", "兴趣收藏"),
    GUITAR("guitar", "吉他", "guitar", "兴趣收藏"),
    PIANO("piano", "钢琴", "obj_452a4421284b0341", "兴趣收藏", "电子琴"),
    TOY("toy", "玩具", "obj_83f97defb8ff2d80", "兴趣收藏"),
    COLLECTION("collection", "收藏品", "obj_441802df53cc52e6", "兴趣收藏", "手办 模型 潮玩"),
    CRAFT("craft", "手工", "hobby_craft", "兴趣收藏"),
    BOOK("book", "书籍", "book", "兴趣收藏", "图书"),
    STATIONERY("stationery", "文具", "office_stationery", "兴趣收藏", "钢笔"),
    OFFICE("office", "办公用品", "office_supplies", "兴趣收藏"),
    PET("pet", "宠物", "cat", "宠物与其他", "猫 狗"),
    PET_GOODS("pet_goods", "宠物用品", "pet_toy", "宠物与其他"),
    BABY("baby", "母婴用品", "obj_359ab250be151184", "宠物与其他", "婴儿 儿童"),
    SOFTWARE("software", "软件", "software", "宠物与其他", "应用 授权"),
    OTHER("other", "其他", "shopping", "宠物与其他", "杂项");

    // Connection types and features aid search but do not identify the object.
    private val terms = (label + " " + aliases).split(' ').filter {
        it.length >= 2 && it !in listOf("蓝牙", "有线", "无线", "降噪", "头戴", "入耳", "安卓", "pc")
    }
    private fun matchScore(name: String) = terms.maxOfOrNull { if (name.contains(it, true)) it.length else 0 } ?: 0

    companion object {
        val groups = entries.map { it.group }.distinct()
        fun from(key: String) = entries.firstOrNull { it.key == key } ?: OTHER

        fun suggest(name: String, label: String): ItemCategory {
            val direct = entries.firstOrNull { it.label == label || it.key.equals(label, true) }
            val match = entries.maxBy { it.matchScore(name) }
            val matched = match.matchScore(name) > 0
            return when {
                matched && (direct == null || direct == DIGITAL || direct == OTHER) -> match
                direct != null -> direct
                label.isNotBlank() -> search(label).firstOrNull() ?: OTHER
                else -> OTHER
            }
        }

        fun search(query: String, group: String = "", hint: String = ""): List<ItemCategory> {
            val tokens = query.trim().lowercase().split(Regex("\\s+")).filter(String::isNotEmpty)
            val matches = entries.filter { category ->
                (group.isEmpty() || category.group == group) && tokens.all { token ->
                    with(category) { token in "$label $aliases $key $group".lowercase() }
                }
            }
            if (tokens.isEmpty() && hint.isBlank()) return matches
            return matches.sortedByDescending { category ->
                if (tokens.isNotEmpty()) when {
                    category.label.equals(query.trim(), true) -> 3
                    category.label.contains(query.trim(), true) -> 2
                    tokens.all { category.aliases.contains(it, true) } -> 1
                    else -> 0
                } else category.matchScore(hint)
            }
        }
    }
}
