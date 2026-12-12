package com.devin.launcher

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.Context
import android.content.Intent

/**
 * Cửa sổ ứng dụng sống: DEVIN giữ widget của ứng dụng (AppWidgetHost) và hiển thị trong ô pip.
 * Chỉ ứng dụng có widget mới hiển thị được như cửa sổ đang cập nhật.
 */
object WidgetHost {
    private const val HOST_ID = 4011
    private var host: AppWidgetHost? = null

    private fun host(ctx: Context): AppWidgetHost =
        host ?: AppWidgetHost(ctx.applicationContext, HOST_ID).also { host = it }

    private fun manager(ctx: Context): AppWidgetManager = AppWidgetManager.getInstance(ctx)

    fun start(ctx: Context) = host(ctx).startListening()
    fun stop(ctx: Context) = host(ctx).stopListening()

    /** Tất cả widget trên máy, sắp theo tên. */
    fun providers(ctx: Context): List<AppWidgetProviderInfo> =
        manager(ctx).installedProviders.sortedBy { it.loadLabel(ctx.packageManager).toString().lowercase() }

    /** Widget thuộc một gói ứng dụng cụ thể. */
    fun providersOf(ctx: Context, pkg: String): List<AppWidgetProviderInfo> =
        providers(ctx).filter { it.provider.packageName == pkg }

    fun newId(ctx: Context): Int = host(ctx).allocateAppWidgetId()

    /** Gắn ngay nếu hệ thống cho phép; trả về false để cần hộp xác nhận. */
    fun tryBind(ctx: Context, id: Int, info: AppWidgetProviderInfo): Boolean =
        manager(ctx).bindAppWidgetIdIfAllowed(id, info.provider)

    fun bindIntent(id: Int, info: AppWidgetProviderInfo): Intent =
        Intent(AppWidgetManager.ACTION_APPWIDGET_BIND)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, info.provider)

    fun configIntent(info: AppWidgetProviderInfo, id: Int): Intent? =
        info.configure?.let { Intent(Intent.ACTION_MAIN).setComponent(it).putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, id) }

    fun providerFor(ctx: Context, id: Int): AppWidgetProviderInfo? =
        if (id < 0) null else manager(ctx).getAppWidgetInfo(id)

    fun createView(ctx: Context, id: Int, info: AppWidgetProviderInfo): AppWidgetHostView =
        host(ctx).createView(ctx, id, info)

    fun release(ctx: Context, id: Int) {
        if (id >= 0) host(ctx).deleteAppWidgetId(id)
    }
}
