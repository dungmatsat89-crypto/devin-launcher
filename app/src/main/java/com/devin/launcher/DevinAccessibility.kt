package com.devin.launcher

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/**
 * Dịch vụ Trợ năng chỉ dùng để thực hiện nút hệ thống Quay lại và Đa nhiệm.
 * Người dùng phải bật DEVIN trong Cài đặt > Trợ năng. DEVIN không đọc nội dung màn hình.
 */
class DevinAccessibility : AccessibilityService() {

    companion object {
        @Volatile
        var instance: DevinAccessibility? = null
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }
}
