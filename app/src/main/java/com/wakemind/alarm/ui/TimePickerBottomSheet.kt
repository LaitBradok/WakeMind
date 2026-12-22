package com.wakemind.alarm.ui

import android.content.res.ColorStateList
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.wakemind.alarm.R
import com.wakemind.alarm.data.AppPreferences
import com.wakemind.alarm.databinding.BottomSheetTimePickerBinding
import com.wakemind.alarm.sleep.SleepPlanner
import com.wakemind.alarm.utils.TimeUtils

/**
 * Нижняя шторка выбора времени пробуждения.
 * Результат отправляется в MainActivity через FragmentResult,
 * поэтому шторка переживает поворот экрана и пересоздание процесса.
 */
class TimePickerBottomSheet : BottomSheetDialogFragment() {

    private var binding: BottomSheetTimePickerBinding? = null

    private var startHour = 7
    private var startMinute = 30
    private var age = 18

    override fun getTheme(): Int {
        return R.style.Theme_WakeMind_BottomSheetDialog
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val saved = savedInstanceState?.takeIf {
            it.containsKey(KEY_HOUR) && it.containsKey(KEY_MINUTE)
        }
        val source = saved ?: arguments

        startHour = (source?.getInt(KEY_HOUR, 7) ?: 7).coerceIn(0, 23)
        startMinute = (source?.getInt(KEY_MINUTE, 30) ?: 30).coerceIn(0, 59)

        age = runCatching {
            AppPreferences(requireContext()).age
        }.getOrDefault(18)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View {
        val sheetBinding = BottomSheetTimePickerBinding.inflate(
            inflater,
            container,
            false
        )
        binding = sheetBinding
        return sheetBinding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val ui = binding ?: return

        ui.wheelHour.setRange(0, 23)
        ui.wheelMinute.setRange(0, 59)
        ui.wheelHour.selectValue(startHour, false)
        ui.wheelMinute.selectValue(startMinute, false)

        ui.wheelHour.onValueChanged = { onWheelChanged() }
        ui.wheelMinute.onValueChanged = { onWheelChanged() }

        ui.chipSleep6.setOnClickListener { applyPreset(360) }
        ui.chipSleep75.setOnClickListener { applyPreset(450) }
        ui.chipSleep9.setOnClickListener { applyPreset(540) }

        ui.btnSheetCancel.setOnClickListener {
            dismissAllowingStateLoss()
        }

        ui.btnSheetSave.setOnClickListener {
            saveAndClose()
        }

        onWheelChanged()
    }

    override fun onStart() {
        super.onStart()

        runCatching {
            val sheetDialog = dialog as? BottomSheetDialog
            sheetDialog?.behavior?.apply {
                state = BottomSheetBehavior.STATE_EXPANDED
                skipCollapsed = true
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)

        val ui = binding ?: return
        outState.putInt(KEY_HOUR, ui.wheelHour.value)
        outState.putInt(KEY_MINUTE, ui.wheelMinute.value)
    }

    override fun onDestroyView() {
        binding?.wheelHour?.onValueChanged = null
        binding?.wheelMinute?.onValueChanged = null
        binding = null
        super.onDestroyView()
    }

    private fun applyPreset(sleepMinutes: Int) {
        val ui = binding ?: return
        val time = SleepPlanner.presetAlarmTime(sleepMinutes)

        runCatching {
            ui.root.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }

        ui.wheelHour.selectValue(time.first, true)
        ui.wheelMinute.selectValue(time.second, true)
    }

    private fun saveAndClose() {
        val ui = binding ?: return

        val result = Bundle().apply {
            putInt(KEY_HOUR, ui.wheelHour.value)
            putInt(KEY_MINUTE, ui.wheelMinute.value)
        }

        parentFragmentManager.setFragmentResult(REQUEST_KEY, result)
        dismissAllowingStateLoss()
    }

    private fun onWheelChanged() {
        val ui = binding ?: return

        val hour = ui.wheelHour.value
        val minute = ui.wheelMinute.value
        val plan = SleepPlanner.plan(hour, minute, age)

        val color = ContextCompat.getColor(
            requireContext(),
            SleepPlanner.colorRes(plan.level)
        )

        ui.tvLiveStatus.text = SleepPlanner.statusTitle(plan)
        ui.tvLiveStatus.setTextColor(color)
        ui.liveDot.backgroundTintList = ColorStateList.valueOf(color)

        ui.tvLiveWhen.text = if (plan.alarmToday) {
            "сегодня в ${TimeUtils.formatTime(hour, minute)}"
        } else {
            "завтра в ${TimeUtils.formatTime(hour, minute)}"
        }

        ui.tvLiveDuration.text = TimeUtils.formatDuration(plan.sleepMinutes)
        ui.tvLiveDuration.setTextColor(color)

        ui.tvLiveCaption.text = "продлится сон, если лечь прямо сейчас"

        ui.liveProgress.progress =
            (plan.ratio * 100f).toInt().coerceIn(2, 100)
        ui.liveProgress.progressTintList = ColorStateList.valueOf(color)

        ui.tvLiveBedtime.text =
            "Чтобы набрать норму " +
                TimeUtils.formatDuration(plan.normMinutes) +
                ", лягте в ${plan.bedtime}"

        updateChip(ui.chipSleep6, 360, hour, minute)
        updateChip(ui.chipSleep75, 450, hour, minute)
        updateChip(ui.chipSleep9, 540, hour, minute)
    }

    private fun updateChip(
        chip: TextView,
        sleepMinutes: Int,
        hour: Int,
        minute: Int
    ) {
        val preset = SleepPlanner.presetAlarmTime(sleepMinutes)
        val selected = preset.first == hour && preset.second == minute

        chip.isSelected = selected
        chip.setTextColor(
            ContextCompat.getColor(
                chip.context,
                if (selected) R.color.white else R.color.text_secondary
            )
        )
    }

    companion object {
        const val TAG = "time_picker_sheet"
        const val REQUEST_KEY = "alarm_time_request"
        const val KEY_HOUR = "hour"
        const val KEY_MINUTE = "minute"

        fun newInstance(hour: Int, minute: Int): TimePickerBottomSheet {
            return TimePickerBottomSheet().apply {
                arguments = Bundle().apply {
                    putInt(KEY_HOUR, hour)
                    putInt(KEY_MINUTE, minute)
                }
            }
        }
    }
}
