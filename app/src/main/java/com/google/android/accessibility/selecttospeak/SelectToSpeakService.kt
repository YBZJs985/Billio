package com.google.android.accessibility.selecttospeak

import com.foldledger.app.core.data.autoaccounting.PaymentAccessibilityService

/**
 * 使用与 Google「随选朗读」相同的服务类名，保持与现有读屏白名单的兼容。
 *
 * 这是 Billio 自己的无障碍服务实现，不包含 Google 的任何代码；实际逻辑全部在父类。
 * 仅用于本机自用分支，服务标签、数据来源与行为均由 Billio 控制。
 */
class SelectToSpeakService : PaymentAccessibilityService()
