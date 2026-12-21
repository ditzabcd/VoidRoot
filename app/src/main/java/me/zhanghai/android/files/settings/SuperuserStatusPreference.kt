/*
 * Copyright (c) 2026 OpenManager
 * All Rights Reserved.
 */

package me.zhanghai.android.files.settings

import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.widget.ImageView
import android.widget.TextView
import androidx.preference.Preference
import androidx.preference.PreferenceViewHolder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch
import me.zhanghai.android.files.R
import me.zhanghai.android.files.provider.root.SuperuserDetector
import me.zhanghai.android.files.util.setImageResourceAtViewSize

class SuperuserStatusPreference : Preference {
    constructor(context: Context) : super(context) { init() }
    constructor(context: Context, attrs: AttributeSet?) : super(context, attrs) { init() }
    constructor(context: Context, attrs: AttributeSet?, defStyleAttr: Int) : super(context, attrs, defStyleAttr) { init() }

    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var status: SuperuserDetector.SuperuserStatus? = null

    private fun init() {
        layoutResource = R.layout.preference_superuser_flag
        isSelectable = false
    }

    override fun onDetached() {
        scope.coroutineContext.cancelChildren()
        super.onDetached()
    }

    fun refresh() {
        scope.launch {
            status = SuperuserDetector.detect(context, forceRefresh = true)
            notifyChanged()
        }
    }

    override fun onBindViewHolder(holder: PreferenceViewHolder) {
        super.onBindViewHolder(holder)
        val card = holder.itemView.findViewById<View>(R.id.cardInnerContainer) ?: return
        val icon = holder.itemView.findViewById<ImageView>(R.id.ivRootIcon) ?: return
        val state = holder.itemView.findViewById<TextView>(R.id.tvSuperuserStatus) ?: return
        val tag = holder.itemView.findViewById<TextView>(R.id.tvJailbreakTag)
        val dfRootIcon = holder.itemView.findViewById<ImageView>(R.id.ivDfRootMini)
        val corner = holder.itemView.findViewById<ImageView>(R.id.ivCornerStatus)
        val header = holder.itemView.findViewById<TextView>(R.id.tvManagerHeader)

        val current = status
        val rootGranted = current?.isRootEnabledInSettings == true && current.isRootGranted
        val detectedManager = current?.type?.let { it != SuperuserDetector.SuperuserType.NONE } == true
        card.setBackgroundResource(if (rootGranted) R.drawable.bg_superuser_card_green else R.drawable.bg_superuser_card_gray)
        icon.setImageResourceAtViewSize(
            if (rootGranted || detectedManager) current!!.type.iconRes else R.drawable.ic_shield_locked
        )
        state.text = when {
            rootGranted -> context.getString(R.string.om_su_status_working)
            detectedManager -> context.getString(R.string.om_su_detected_format, current!!.type.displayName)
            else -> context.getString(R.string.om_no_root)
        }
        state.setTextColor(if (rootGranted) 0xFFFFFFFF.toInt() else 0xFFE2E8F0.toInt())
        header?.apply {
            visibility = if (rootGranted || detectedManager) View.VISIBLE else View.GONE
            text = if (rootGranted || detectedManager) current!!.type.displayName else ""
        }
        tag?.apply {
            visibility = if (rootGranted && current?.hasDfRoot == true) View.VISIBLE else View.GONE
            if (visibility == View.VISIBLE) setText(R.string.om_jailbreak_root_tag)
        }
        dfRootIcon?.apply {
            visibility = if (rootGranted && current?.hasDfRoot == true) View.VISIBLE else View.GONE
            if (visibility == View.VISIBLE) setImageResourceAtViewSize(R.drawable.ic_root_dfroot)
        }
        corner?.apply {
            setImageResourceAtViewSize(if (rootGranted) R.drawable.ic_check_circle_green else R.drawable.ic_circle_error_red)
            visibility = View.VISIBLE
        }

        holder.itemView.findViewById<View>(R.id.cardSuperuserFlag)?.setOnClickListener {
            scope.launch {
                status = SuperuserDetector.detect(context, forceRefresh = true)
                notifyChanged()
                val latest = status ?: return@launch
                com.google.android.material.dialog.MaterialAlertDialogBuilder(context)
                    .setTitle(latest.title)
                    .setMessage(buildString {
                        append(latest.subtitle)
                        latest.suVersion?.let { append("\n\nSU: ").append(it) }
                        latest.detectedBinaryPath?.let { append("\nPath: ").append(it) }
                        latest.managerPackage?.let { append("\nManager: ").append(it) }
                    })
                    .setIcon(latest.type.iconRes)
                    .setPositiveButton(android.R.string.ok, null)
                    .apply {
                        latest.managerPackage?.let { pkg ->
                            context.packageManager.getLaunchIntentForPackage(pkg)?.let { intent ->
                                setNeutralButton(context.getString(R.string.om_su_btn_open_mgr_format, latest.type.displayName)) { _, _ ->
                                    context.startActivity(intent)
                                }
                            }
                        }
                    }
                    .show()
            }
        }

        if (current == null) {
            scope.launch {
                status = SuperuserDetector.detect(context)
                notifyChanged()
            }
        }
    }
}
