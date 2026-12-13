package com.carmore.app

import android.app.Activity
import android.app.AlertDialog

internal fun Activity.showProjectionMenu(
    connected: Boolean,
    disconnect: () -> Unit,
    hold: () -> Unit,
    dismissed: () -> Unit,
): AlertDialog {
    val builder = AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
        .setMessage("彻底断开 CarPlay 并停止自动重连？")
        .setNeutralButton("彻底断开") { _, _ -> disconnect() }
        .setNegativeButton("取消", null)
        .setOnDismissListener { dismissed() }
    if (connected) {
        builder.setMessage("选择后台保持，或彻底断开 CarPlay 并停止自动重连。")
            .setPositiveButton("后台保持") { _, _ -> hold() }
    }
    return builder.show()
}
