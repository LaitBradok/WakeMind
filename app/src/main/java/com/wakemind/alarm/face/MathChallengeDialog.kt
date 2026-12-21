package com.wakemind.alarm.face

import android.content.Context
import android.view.LayoutInflater
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import androidx.appcompat.app.AlertDialog
import androidx.core.content.ContextCompat
import com.wakemind.alarm.R
import com.wakemind.alarm.databinding.DialogMathBinding
import kotlin.random.Random

object MathChallengeDialog {

    private const val REQUIRED = 3

    private class Problem(val text: String, val answer: Int)

    private fun generate(): Problem {
        return when (Random.nextInt(3)) {
            0 -> {
                val a = Random.nextInt(12, 30)
                val b = Random.nextInt(6, 20)
                val c = Random.nextInt(11, 90)
                Problem("$a × $b + $c", a * b + c)
            }

            1 -> {
                val a = Random.nextInt(11, 40)
                val b = Random.nextInt(11, 40)
                val c = Random.nextInt(3, 9)
                val d = Random.nextInt(10, 80)
                Problem("($a + $b) × $c − $d", (a + b) * c - d)
            }

            else -> {
                val a = Random.nextInt(12, 25)
                val b = Random.nextInt(6, 15)
                val c = Random.nextInt(12, 25)
                val d = Random.nextInt(4, 12)
                Problem("$a × $b − $c × $d", a * b - c * d)
            }
        }
    }

    fun show(context: Context, onSolved: () -> Unit) {

        val binding = DialogMathBinding.inflate(
            LayoutInflater.from(context)
        )

        val dialog = AlertDialog.Builder(context)
            .setView(binding.root)
            .setCancelable(false)
            .create()

        var solved = 0
        var problem = generate()

        fun render() {
            binding.tvMathProgress.text =
                "Пример ${solved + 1} из $REQUIRED"
            binding.tvMathQuestion.text = "${problem.text} = ?"
            binding.etMathAnswer.setText("")
        }

        fun check() {

            val answer = binding.etMathAnswer.text
                .toString()
                .trim()
                .toIntOrNull()

            if (answer != null && answer == problem.answer) {

                solved++

                if (solved >= REQUIRED) {
                    dialog.dismiss()
                    onSolved()
                    return
                }

                problem = generate()
                render()

                binding.tvMathStatus.setTextColor(
                    ContextCompat.getColor(context, R.color.success)
                )
                binding.tvMathStatus.text =
                    context.getString(R.string.math_correct)

            } else {

                solved = 0
                problem = generate()
                render()

                binding.tvMathStatus.setTextColor(
                    ContextCompat.getColor(context, R.color.error)
                )
                binding.tvMathStatus.text =
                    context.getString(R.string.math_wrong)
            }
        }

        binding.btnCheckAnswer.setOnClickListener { check() }

        binding.btnCancelMath.setOnClickListener {
            dialog.dismiss()
        }

        binding.etMathAnswer.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE ||
                actionId == EditorInfo.IME_ACTION_GO
            ) {
                check()
                true
            } else {
                false
            }
        }

        binding.tvMathStatus.text = ""
        render()

        dialog.window?.setBackgroundDrawableResource(
            android.R.color.transparent
        )
        dialog.window?.setSoftInputMode(
            WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
        )

        dialog.show()
    }
}
