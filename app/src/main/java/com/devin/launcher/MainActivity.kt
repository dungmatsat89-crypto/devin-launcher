package com.devin.launcher

import android.app.Activity
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.Color
import android.os.Bundle
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.AbsListView
import android.widget.BaseAdapter
import android.widget.GridView
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {

    // ====== CHỈNH Ở ĐÂY ======
    private val textSizeSp = 20f      // cỡ chữ tên app (tăng nếu thấy nhỏ)
    private val iconSizeDp = 80       // cỡ icon
    private val columns = 6           // số cột
    // =========================

    private lateinit var grid: GridView
    private var apps: List<ResolveInfo> = emptyList()

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        grid = GridView(this).apply {
            numColumns = columns
            setBackgroundColor(Color.parseColor("#101418"))
            setPadding(dp(16), dp(16), dp(16), dp(16))
            verticalSpacing = dp(16)
            horizontalSpacing = dp(16)
            stretchMode = GridView.STRETCH_COLUMN_WIDTH
            setOnItemClickListener { _, _, position, _ ->
                val pkg = apps[position].activityInfo.packageName
                val launch = packageManager.getLaunchIntentForPackage(pkg)
                if (launch != null) startActivity(launch)
            }
        }
        setContentView(grid)
        loadApps()
    }

    override fun onResume() {
        super.onResume()
        loadApps()
    }

    private fun loadApps() {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        apps = packageManager.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != packageName }
            .sortedBy { it.loadLabel(packageManager).toString().lowercase() }
        grid.adapter = AppAdapter()
    }

    @Deprecated("Giữ launcher ở màn hình chính")
    override fun onBackPressed() {
        // không làm gì
    }

    inner class AppAdapter : BaseAdapter() {
        override fun getCount() = apps.size
        override fun getItem(position: Int) = apps[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            val info = apps[position]

            val icon = ImageView(this@MainActivity).apply {
                setImageDrawable(info.loadIcon(packageManager))
                layoutParams = LinearLayout.LayoutParams(dp(iconSizeDp), dp(iconSizeDp))
            }
            val label = TextView(this@MainActivity).apply {
                text = info.loadLabel(packageManager)
                setTextColor(Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
            return LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(12), dp(8), dp(12))
                layoutParams = AbsListView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
                addView(icon)
                addView(label)
            }
        }
    }
}
