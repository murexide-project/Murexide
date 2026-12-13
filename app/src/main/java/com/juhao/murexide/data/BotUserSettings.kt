package com.juhao.murexide.data

data class BotUserSettingsItem(
    val id: String,
    val type: String,
    val title: String,
    val options: List<String>,
    val value: String,
    val placeholder: String,
    val selectIndex: Int,
    val selectValue: String,
    val selectStatus: List<Boolean>
)

object BotSettingsFieldType {
    const val RADIO = "radio"
    const val INPUT = "input"
    const val SWITCH = "switch"
    const val CHECKBOX = "checkbox"
    const val TEXTAREA = "textarea"
    const val SELECT = "select"

    val ALL = setOf(RADIO, INPUT, SWITCH, CHECKBOX, TEXTAREA, SELECT)

    fun normalize(type: String, key: Int?): String = when (val name = type.trim().lowercase()) {
        "text" -> INPUT
        "text-area", "text_area" -> TEXTAREA
        "dropdown", "picker" -> SELECT
        "multi-select", "multi_select" -> CHECKBOX
        "" -> when (key) {
            0 -> RADIO
            2 -> SWITCH
            3 -> CHECKBOX
            4 -> TEXTAREA
            5 -> SELECT
            else -> INPUT
        }
        else -> name
    }
}