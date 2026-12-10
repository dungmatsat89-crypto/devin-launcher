package com.devin.launcher

import android.app.AlertDialog
import android.content.Context
import android.content.pm.ResolveInfo
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

/** Hộp chọn ứng dụng dùng chung cho dấu + ghim, lưới trang và chọn ứng dụng cho trang. */
object AppPicker {
    fun show(ctx: Context, apps: List<ResolveInfo>, title: String, onPick: (ResolveInfo) -> Unit) {
        val list = ListView(ctx)
        list.adapter = object : BaseAdapter() {
            override fun getCount(): Int = apps.size
            override fun getItem(position: Int): Any = apps[position]
            override fun getItemId(position: Int): Long = position.toLong()
            override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
                val info = apps[position]
                return LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(UI.dp(ctx, 12), UI.dp(ctx, 10), UI.dp(ctx, 12), UI.dp(ctx, 10))
                    addView(ImageView(ctx).apply { setImageDrawable(info.loadIcon(ctx.packageManager)) },
                        LinearLayout.LayoutParams(UI.dp(ctx, 52), UI.dp(ctx, 52)))
                    addView(TextView(ctx).apply {
                        text = info.loadLabel(ctx.packageManager)
                        textSize = 20f
                        setTextColor(UI.textColor(UI.isDark(ctx.getSharedPreferences("devin", Context.MODE_PRIVATE))))
                    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { leftMargin = UI.dp(ctx, 16) })
                }
            }
        }
        val dialog = AlertDialog.Builder(ctx).setTitle(title).setView(list)
            .setNegativeButton("Hủy", null).create()
        list.setOnItemClickListener { _, _, pos, _ ->
            dialog.dismiss()
            onPick(apps[pos])
        }
        dialog.show()
    }
}
