package com.foldledger.app.core.data.autoaccounting

/** Read-only diagnostics. Has no ReceiptVisit, payment signal, queue or overlay capability. */
internal class TransferDetailProbe {
    data class Target(val window: PaymentWindow, val route: PaymentRoute, val started: Long, val session: Long)

    private var current: Target? = null

    fun clear() { current = null }

    fun select(window: PaymentWindow, route: PaymentRoute, now: Long, session: Long): Target? {
        val last = current?.takeIf { it.session == session && now - it.started in 0..10_000L }
        current = when {
            session == 0L || window.source != PaymentSource.WECHAT || window.id < 0 -> null
            route == PaymentRoute.VIEW -> last
            last != null && last.window == window && last.route == route -> last
            route == PaymentRoute.TRANSFER_DETAIL -> Target(window, route, now, session)
            route == PaymentRoute.BILL && last?.route == PaymentRoute.TRANSFER_DETAIL && last.window != window ->
                last.copy(window = window, route = route)
            else -> null
        }
        return current?.takeIf { it.window == window }
    }

    fun valid(target: Target, now: Long, session: Long): Boolean =
        current == target && session == target.session && now - target.started in 0..10_000L
}
