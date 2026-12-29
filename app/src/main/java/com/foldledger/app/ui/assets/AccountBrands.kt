package com.foldledger.app.ui.assets
import com.foldledger.app.ui.components.foldConcentricSelection

import androidx.compose.foundation.Image
import androidx.compose.ui.platform.testTag
import com.foldledger.app.core.data.DisplayIcon
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import com.foldledger.app.core.designsystem.FoldLedgerWorkspaceTokens as Workspace
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.*
import com.foldledger.app.R
import com.foldledger.app.core.database.entity.*
import com.foldledger.app.core.designsystem.FoldLedgerColors as Colors
import com.foldledger.app.ui.components.*
import com.foldledger.app.ui.designpreview.PreviewIconKey
import com.foldledger.app.ui.designpreview.previewIcon

internal enum class BrandGroup(val title: String) { CREDIT("信用与分期"), WALLET("支付平台"), BANK("银行") }

internal class AccountBrand(val key: String, val title: String, val logo: Int, val group: BrandGroup, vararg aliases: String) {
    val names = listOf(title) + aliases
}

// Only used for display. Choosing a logo must never authorize a debit or match a receipt.
internal val accountBrands = listOf(
    AccountBrand("huabei", "花呗", R.drawable.asset_logo_huabei, BrandGroup.CREDIT, "蚂蚁花呗", "支付宝花呗"),
    AccountBrand("baitiao", "京东白条", R.drawable.asset_logo_baitiao, BrandGroup.CREDIT, "白条"),
    AccountBrand("douyin", "抖音月付", R.drawable.asset_logo_douyin, BrandGroup.CREDIT, "抖音"),
    AccountBrand("meituan", "美团月付", R.drawable.asset_logo_meituan, BrandGroup.CREDIT, "美团"),
    AccountBrand("fenqile", "分期乐", R.drawable.asset_logo_fenqile, BrandGroup.CREDIT),
    AccountBrand("vipshop", "唯品花", R.drawable.asset_logo_vipshop, BrandGroup.CREDIT, "唯品会"),
    AccountBrand("suning", "苏宁任性付", R.drawable.asset_logo_suning, BrandGroup.CREDIT, "任性付"),
    AccountBrand("ctrip", "携程拿去花", R.drawable.asset_logo_ctrip, BrandGroup.CREDIT, "拿去花"),
    AccountBrand("duxiaoman", "度小满", R.drawable.asset_logo_duxiaoman, BrandGroup.CREDIT, "有钱花"),
    AccountBrand("anyihua", "安逸花", R.drawable.asset_logo_anyihua, BrandGroup.CREDIT),
    AccountBrand("zhaolian", "招联金融", R.drawable.asset_logo_zhaolian, BrandGroup.CREDIT, "招联好期贷"),
    AccountBrand("pdd", "拼多多先用后付", R.drawable.asset_logo_pdd, BrandGroup.CREDIT, "多多支付"),
    AccountBrand("jd", "京东金融", R.drawable.asset_logo_jd, BrandGroup.CREDIT, "京东金条"),
    AccountBrand("wechat", "微信", R.drawable.asset_logo_wechat, BrandGroup.WALLET, "微信零钱", "微信分付", "分付"),
    AccountBrand("alipay", "支付宝", R.drawable.asset_logo_alipay, BrandGroup.WALLET, "借呗"),
    AccountBrand("unionpay", "云闪付", R.drawable.asset_logo_unionpay, BrandGroup.WALLET),
    AccountBrand("mybank", "网商银行", R.drawable.asset_logo_mybank, BrandGroup.BANK),
    AccountBrand("webank", "微众银行", R.drawable.asset_logo_webank, BrandGroup.BANK, "微粒贷"),
    AccountBrand("icbc", "工商银行", R.drawable.asset_logo_icbc, BrandGroup.BANK, "工行"),
    AccountBrand("abc", "农业银行", R.drawable.asset_logo_abc, BrandGroup.BANK, "农行"),
    AccountBrand("boc", "中国银行", R.drawable.asset_logo_boc, BrandGroup.BANK, "中行"),
    AccountBrand("ccb", "建设银行", R.drawable.asset_logo_ccb, BrandGroup.BANK, "建行"),
    AccountBrand("comm", "交通银行", R.drawable.asset_logo_comm, BrandGroup.BANK, "交行"),
    AccountBrand("psbc", "邮政储蓄银行", R.drawable.asset_logo_psbc, BrandGroup.BANK, "邮储", "邮政银行", "邮储银行"),
    AccountBrand("cmb", "招商银行", R.drawable.asset_logo_cmb, BrandGroup.BANK, "招行", "招商"),
    AccountBrand("citic", "中信银行", R.drawable.asset_logo_citic, BrandGroup.BANK, "中信"),
    AccountBrand("spdb", "浦发银行", R.drawable.asset_logo_spdb, BrandGroup.BANK, "浦发", "上海浦东发展银行"),
    AccountBrand("ceb", "光大银行", R.drawable.asset_logo_ceb, BrandGroup.BANK, "光大"),
    AccountBrand("cmbc", "民生银行", R.drawable.asset_logo_cmbc, BrandGroup.BANK, "民生"),
    AccountBrand("cib", "兴业银行", R.drawable.asset_logo_cib, BrandGroup.BANK, "兴业"),
    AccountBrand("spabank", "平安银行", R.drawable.asset_logo_spabank, BrandGroup.BANK, "平安"),
    AccountBrand("gdb", "广发银行", R.drawable.asset_logo_gdb, BrandGroup.BANK, "广发"),
    AccountBrand("hxbank", "华夏银行", R.drawable.asset_logo_hxbank, BrandGroup.BANK, "华夏"),
    AccountBrand("czbank", "浙商银行", R.drawable.asset_logo_czbank, BrandGroup.BANK, "浙商"),
    AccountBrand("bohaib", "渤海银行", R.drawable.asset_logo_bohaib, BrandGroup.BANK, "渤海"),
    AccountBrand("egbank", "恒丰银行", R.drawable.asset_logo_egbank, BrandGroup.BANK, "恒丰"),
    AccountBrand("bjbank", "北京银行", R.drawable.asset_logo_bjbank, BrandGroup.BANK),
    AccountBrand("shbank", "上海银行", R.drawable.asset_logo_shbank, BrandGroup.BANK),
    AccountBrand("jsbank", "江苏银行", R.drawable.asset_logo_jsbank, BrandGroup.BANK),
    AccountBrand("nbbank", "宁波银行", R.drawable.asset_logo_nbbank, BrandGroup.BANK),
    AccountBrand("njcb", "南京银行", R.drawable.asset_logo_njcb, BrandGroup.BANK),
    AccountBrand("hzcb", "杭州银行", R.drawable.asset_logo_hzcb, BrandGroup.BANK),
    AccountBrand("gcb", "广州银行", R.drawable.asset_logo_gcb, BrandGroup.BANK),
    AccountBrand("hsbank", "徽商银行", R.drawable.asset_logo_hsbank, BrandGroup.BANK),
    AccountBrand("cdcb", "成都银行", R.drawable.asset_logo_cdcb, BrandGroup.BANK),
    AccountBrand("cqbank", "重庆银行", R.drawable.asset_logo_cqbank, BrandGroup.BANK),
    AccountBrand("cscb", "长沙银行", R.drawable.asset_logo_cscb, BrandGroup.BANK),
    AccountBrand("xabank", "西安银行", R.drawable.asset_logo_xabank, BrandGroup.BANK),
    AccountBrand("bosz", "苏州银行", R.drawable.asset_logo_bosz, BrandGroup.BANK),
    AccountBrand("qdccb", "青岛银行", R.drawable.asset_logo_qdccb, BrandGroup.BANK),
    AccountBrand("tccb", "天津银行", R.drawable.asset_logo_tccb, BrandGroup.BANK),
    AccountBrand("zzbank", "郑州银行", R.drawable.asset_logo_zzbank, BrandGroup.BANK),
    AccountBrand("bhb", "河北银行", R.drawable.asset_logo_bhb, BrandGroup.BANK),
    AccountBrand("hbc", "湖北银行", R.drawable.asset_logo_hbc, BrandGroup.BANK),
    AccountBrand("dlb", "大连银行", R.drawable.asset_logo_dlb, BrandGroup.BANK),
    AccountBrand("jlbank", "吉林银行", R.drawable.asset_logo_jlbank, BrandGroup.BANK),
    AccountBrand("hkb", "汉口银行", R.drawable.asset_logo_hkb, BrandGroup.BANK),
    AccountBrand("qlbank", "齐鲁银行", R.drawable.asset_logo_qlbank, BrandGroup.BANK),
    AccountBrand("sjbank", "盛京银行", R.drawable.asset_logo_sjbank, BrandGroup.BANK),
    AccountBrand("bod", "东莞银行", R.drawable.asset_logo_bod, BrandGroup.BANK),
    AccountBrand("wzcb", "温州银行", R.drawable.asset_logo_wzcb, BrandGroup.BANK),
    AccountBrand("tzcb", "台州银行", R.drawable.asset_logo_tzcb, BrandGroup.BANK),
    AccountBrand("grcb", "广州农商银行", R.drawable.asset_logo_grcb, BrandGroup.BANK, "广州农村商业银行"),
    AccountBrand("shrcb", "上海农商银行", R.drawable.asset_logo_shrcb, BrandGroup.BANK, "上海农商银行"),
    AccountBrand("bjrcb", "北京农商银行", R.drawable.asset_logo_bjrcb, BrandGroup.BANK, "北京农商银行"),
    AccountBrand("srcb", "深圳农商银行", R.drawable.asset_logo_srcb, BrandGroup.BANK, "深圳农商银行"),
    AccountBrand("hsbc", "汇丰银行", R.drawable.asset_logo_hsbc, BrandGroup.BANK),
    AccountBrand("hkbea", "东亚银行", R.drawable.asset_logo_hkbea, BrandGroup.BANK),
)

internal const val GENERIC_CARD = "generic_card"

internal fun resolveBrand(key: String?, name: String, kind: AssetAccountKind): AccountBrand? {
    if (key == GENERIC_CARD) return null
    accountBrands.find { it.key == key }?.let { return it }
    val label = name.filterNot(Char::isWhitespace)
    val match = accountBrands.mapNotNull { brand ->
        brand.names.filter { it in label }.maxOfOrNull { it.length }?.let { brand to it }
    }.maxByOrNull { it.second }
    return match?.first ?: accountBrands.find { key in it.names } ?: when (kind) {
        AssetAccountKind.WECHAT -> accountBrands.first { it.key == "wechat" }
        AssetAccountKind.ALIPAY -> accountBrands.first { it.key == "alipay" }
        else -> null
    }
}

@Composable
internal fun AccountLogo(account: AssetAccountEntity, size: Dp) {
    val brand = remember(account.brandIconKey, account.name, account.kind) {
        resolveBrand(account.brandIconKey, account.name, account.kindType)
    }
    AccountMark(account.brandIconKey, null, brand, size, account.kindType)
}

@Composable
private fun AccountMark(key: String?, pending: ByteArray?, brand: AccountBrand?, size: Dp, kind: AssetAccountKind) {
    if (key != null && DisplayIcon.filePattern.matches(key)) {
        AccountPhotoMark(key, pending, size) { BrandMark(null, size) }
    } else BrandMark(brand, size, if (key == GENERIC_CARD) AssetAccountKind.BANK_CARD else kind)
}

@Composable
private fun BrandMark(brand: AccountBrand?, size: Dp, fallback: AssetAccountKind = AssetAccountKind.BANK_CARD) {
    if (brand == null) {
        Box(Modifier.size(size).background(Colors.WarmSoftSurface, CircleShape), contentAlignment = Alignment.Center) {
            Icon(previewIcon(assetKindIcon(fallback)), null, Modifier.size(size * .68f), tint = Colors.WarmSecondaryInk)
        }
        return
    }
    val bitmap = ImageBitmap.imageResource(brand.logo)
    val mark = remember(bitmap) {
        // The Huabei source lockup has its symbol on the left followed by the wordmark.
        BitmapPainter(bitmap, srcSize = IntSize(minOf(bitmap.width, bitmap.height), bitmap.height))
    }
    val inset = if (brand.group == BrandGroup.BANK || brand.key in listOf("huabei", "baitiao")) size * .09f else 0.dp
    Image(mark, null, Modifier.size(size).clip(Workspace.ChipShape).background(Colors.BrandWhite).padding(inset))
}

@Composable
internal fun BrandField(key: String?, name: String, kind: AssetAccountKind, pending: ByteArray?, pick: (String?, AccountBrand?, ByteArray?) -> Unit) {
    var show by rememberSaveable { mutableStateOf(false) }
    val brand = remember(key, name, kind) { resolveBrand(key, name, kind) }
    val photo = key?.takeIf(DisplayIcon.filePattern::matches)
    val label = if (photo != null) "自定义图片" else when (key) {
        GENERIC_CARD -> "通用卡片"
        null -> brand?.let { "自动 · " + it.title } ?: "自动识别"
        else -> brand?.title ?: "自动识别"
    }
    BillioFormSelectRow("账户图标", label, { show = true }, valueLeading = { AccountMark(key, pending, brand, 23.dp, kind) })
    FoldLedgerRetainedOverlay(Unit.takeIf { show }) { _, open ->
        FoldLedgerBottomSheet("账户图标", onDismiss = { show = false }, open = open, size = OverlaySize.FORM) {
            BillioOptionRow("自动识别", key == null, { pick(null, null, null); show = false })
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.weight(1f)) {
                    BillioOptionRow("通用卡片", key == GENERIC_CARD, { pick(GENERIC_CARD, null, null); show = false },
                        leading = { BrandMark(null, 25.dp) }, showBottomDivider = false)
                }
                AccountPhotoButton(photo, pending) { file, bytes ->
                    pick(file, null, bytes)
                    show = false
                }
            }
            androidx.compose.material3.HorizontalDivider(thickness = Workspace.DividerThickness, color = Colors.WarmLine)
            BrandGroup.entries.forEach { group ->
                BillioSectionLabel(group.title)
                accountBrands.filter { it.group == group }.chunked(4).forEach { row ->
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        row.forEach { item ->
                            val selected = key == item.key
                            Column(Modifier.weight(1f)
                                .foldConcentricSelection(
                                    selected = selected,
                                    shape = Workspace.ControlShape,
                                    idle = androidx.compose.ui.graphics.Color.Transparent,
                                    compact = true
                                )
                                .selectable(selected, role = Role.RadioButton) { pick(item.key, item, null); show = false }
                                .padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                BrandMark(item, 33.dp)
                                Text(item.title, fontSize = 11.sp, lineHeight = 14.sp, color = Colors.WarmInk,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                            }
                        }
                        repeat(4 - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}
