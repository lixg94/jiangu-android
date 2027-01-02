package cn.jiangu.app.domain.model

import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

enum class ScreeningGroupOperator { ALL, ANY }
enum class ScreeningValueType { NUMBER, TEXT, BOOLEAN }
enum class ScreeningOperator { EQ, NE, GT, GTE, LT, LTE, BETWEEN, IN, NOT_IN, IS_TRUE, IS_FALSE }
enum class ScreeningOutcome { PASS, FAIL, UNKNOWN }

sealed interface ScreeningValue {
    data class Number(val value: BigDecimal) : ScreeningValue
    data class Text(val value: String) : ScreeningValue
    data class BooleanValue(val value: Boolean) : ScreeningValue
}

data class ScreeningFieldDefinition(
    val id: String,
    val valueType: ScreeningValueType,
    val canonicalUnit: String,
    val allowedOperators: Set<ScreeningOperator>,
    val available: Boolean = false,
    val unavailableReason: String? = null
)

data class ScreeningCondition(
    val id: UUID,
    val fieldId: String,
    val operator: ScreeningOperator,
    val values: List<ScreeningValue>
)

data class ScreeningDefinition(
    val id: UUID,
    val name: String,
    val version: Long,
    val groupOperator: ScreeningGroupOperator,
    val conditions: List<ScreeningCondition>,
    val enabled: Boolean = true
)

data class ScreeningObservedValue(
    val value: ScreeningValue,
    val unit: String,
    val sourceId: String?,
    val asOf: Instant?,
    val quality: ObservationQuality
)

enum class ObservationQuality { VALID, STALE, INVALID, MISSING }

data class ScreeningConditionResult(
    val conditionId: UUID,
    val fieldId: String,
    val outcome: ScreeningOutcome,
    val observed: ScreeningObservedValue?,
    val reasonCode: String?,
    val explanation: String
)

data class ScreeningSecurityResult(
    val securityId: SecurityId,
    val outcome: ScreeningOutcome,
    val conditions: List<ScreeningConditionResult>
)

object ScreeningRuleValidator {
    fun validate(
        definition: ScreeningDefinition,
        catalogue: Map<String, ScreeningFieldDefinition>
    ): List<String> {
        val errors = mutableListOf<String>()
        if (definition.name.isBlank()) errors += "筛选名称不能为空"
        if (definition.version < 1L) errors += "规则版本必须大于 0"
        if (definition.conditions.isEmpty()) errors += "至少添加一个筛选条件"
        if (definition.conditions.size > 20) errors += "第一版最多支持 20 个筛选条件"
        if (definition.conditions.map { it.id }.distinct().size != definition.conditions.size) {
            errors += "筛选条件 ID 不能重复"
        }
        definition.conditions.forEachIndexed { index, condition ->
            val prefix = "条件 ${index + 1}"
            val field = catalogue[condition.fieldId]
            if (field == null) {
                errors += "$prefix：未知字段 ${condition.fieldId}"
                return@forEachIndexed
            }
            if (!field.available) errors += "$prefix：字段暂不可用"
            if (condition.operator !in field.allowedOperators) {
                errors += "$prefix：字段不支持该操作符"
            }
            val typeCompatible = when (field.valueType) {
                ScreeningValueType.NUMBER -> condition.operator in setOf(
                    ScreeningOperator.EQ, ScreeningOperator.NE, ScreeningOperator.GT,
                    ScreeningOperator.GTE, ScreeningOperator.LT, ScreeningOperator.LTE,
                    ScreeningOperator.BETWEEN
                )
                ScreeningValueType.TEXT -> condition.operator in setOf(
                    ScreeningOperator.EQ, ScreeningOperator.NE,
                    ScreeningOperator.IN, ScreeningOperator.NOT_IN
                )
                ScreeningValueType.BOOLEAN -> condition.operator in setOf(
                    ScreeningOperator.IS_TRUE, ScreeningOperator.IS_FALSE
                )
            }
            if (!typeCompatible) {
                errors += "$prefix：操作符与字段类型不兼容"
            }
            val validCount = when (condition.operator) {
                ScreeningOperator.BETWEEN -> condition.values.size == 2
                ScreeningOperator.IS_TRUE, ScreeningOperator.IS_FALSE -> condition.values.isEmpty()
                ScreeningOperator.IN, ScreeningOperator.NOT_IN -> condition.values.isNotEmpty()
                else -> condition.values.size == 1
            }
            if (!validCount) {
                errors += "$prefix：阈值数量不正确"
                return@forEachIndexed
            }
            if (condition.values.any { valueType(it) != field.valueType }) {
                errors += "$prefix：阈值类型与字段类型不匹配"
                return@forEachIndexed
            }
            if (condition.operator == ScreeningOperator.BETWEEN) {
                val lower = (condition.values[0] as? ScreeningValue.Number)?.value
                val upper = (condition.values[1] as? ScreeningValue.Number)?.value
                if (lower != null && upper != null && lower > upper) {
                    errors += "$prefix：区间下限不能大于上限"
                }
            }
            if (condition.operator in setOf(ScreeningOperator.IN, ScreeningOperator.NOT_IN)) {
                if (condition.values.isEmpty()) errors += "$prefix：集合阈值不能为空"
                if (condition.values.distinct().size != condition.values.size) {
                    errors += "$prefix：集合阈值不能重复"
                }
            }
        }
        return errors
    }

    private fun valueType(value: ScreeningValue): ScreeningValueType = when (value) {
        is ScreeningValue.Number -> ScreeningValueType.NUMBER
        is ScreeningValue.Text -> ScreeningValueType.TEXT
        is ScreeningValue.BooleanValue -> ScreeningValueType.BOOLEAN
    }
}

object ScreeningEvaluator {
    fun evaluate(
        securityId: SecurityId,
        definition: ScreeningDefinition,
        catalogue: Map<String, ScreeningFieldDefinition>,
        observations: Map<String, ScreeningObservedValue>
    ): ScreeningSecurityResult {
        val validationErrors = ScreeningRuleValidator.validate(definition, catalogue)
        if (validationErrors.isNotEmpty()) {
            val unknowns = definition.conditions.map { condition ->
                ScreeningConditionResult(
                    condition.id, condition.fieldId, ScreeningOutcome.UNKNOWN, null,
                    "INVALID_RULE", validationErrors.joinToString("；")
                )
            }
            return ScreeningSecurityResult(securityId, ScreeningOutcome.UNKNOWN, unknowns)
        }
        val results = definition.conditions.map { condition ->
            evaluateCondition(condition, catalogue.getValue(condition.fieldId), observations[condition.fieldId])
        }
        val outcome = when (definition.groupOperator) {
            ScreeningGroupOperator.ALL -> when {
                results.any { it.outcome == ScreeningOutcome.FAIL } -> ScreeningOutcome.FAIL
                results.all { it.outcome == ScreeningOutcome.PASS } -> ScreeningOutcome.PASS
                else -> ScreeningOutcome.UNKNOWN
            }
            ScreeningGroupOperator.ANY -> when {
                results.any { it.outcome == ScreeningOutcome.PASS } -> ScreeningOutcome.PASS
                results.all { it.outcome == ScreeningOutcome.FAIL } -> ScreeningOutcome.FAIL
                else -> ScreeningOutcome.UNKNOWN
            }
        }
        return ScreeningSecurityResult(securityId, outcome, results)
    }

    private fun evaluateCondition(
        condition: ScreeningCondition,
        field: ScreeningFieldDefinition,
        observed: ScreeningObservedValue?
    ): ScreeningConditionResult {
        fun unknown(code: String, message: String) = ScreeningConditionResult(
            condition.id, condition.fieldId, ScreeningOutcome.UNKNOWN, observed, code, message
        )
        if (observed == null || observed.quality == ObservationQuality.MISSING) {
            return unknown("MISSING_VALUE", "缺少字段数据，无法判断")
        }
        if (observed.quality != ObservationQuality.VALID) {
            return unknown("UNUSABLE_QUALITY", "数据质量不可用：${observed.quality}")
        }
        if (observed.sourceId.isNullOrBlank() || observed.asOf == null) {
            return unknown("MISSING_PROVENANCE", "缺少数据来源或观察时间")
        }
        if (observed.unit != field.canonicalUnit) {
            return unknown("UNIT_MISMATCH", "数据单位与字段定义不一致")
        }
        if (valueType(observed.value) != field.valueType) {
            return unknown("VALUE_TYPE_MISMATCH", "观察值类型与字段定义不一致")
        }
        val passed = compare(condition.operator, observed.value, condition.values)
            ?: return unknown("TYPE_MISMATCH", "观察值类型与规则不匹配")
        return ScreeningConditionResult(
            condition.id, condition.fieldId,
            if (passed) ScreeningOutcome.PASS else ScreeningOutcome.FAIL,
            observed, null,
            if (passed) "满足条件" else "不满足条件"
        )
    }

    private fun valueType(value: ScreeningValue): ScreeningValueType = when (value) {
        is ScreeningValue.Number -> ScreeningValueType.NUMBER
        is ScreeningValue.Text -> ScreeningValueType.TEXT
        is ScreeningValue.BooleanValue -> ScreeningValueType.BOOLEAN
    }

    private fun compare(
        operator: ScreeningOperator,
        observed: ScreeningValue,
        thresholds: List<ScreeningValue>
    ): Boolean? {
        return when (observed) {
            is ScreeningValue.Number -> {
                val first = (thresholds.firstOrNull() as? ScreeningValue.Number)?.value ?: return null
                val comparison = observed.value.compareTo(first)
                when (operator) {
                    ScreeningOperator.EQ -> comparison == 0
                    ScreeningOperator.NE -> comparison != 0
                    ScreeningOperator.GT -> comparison > 0
                    ScreeningOperator.GTE -> comparison >= 0
                    ScreeningOperator.LT -> comparison < 0
                    ScreeningOperator.LTE -> comparison <= 0
                    ScreeningOperator.BETWEEN -> {
                        val upper = (thresholds.getOrNull(1) as? ScreeningValue.Number)?.value ?: return null
                        observed.value >= first && observed.value <= upper
                    }
                    else -> return null
                }
            }
            is ScreeningValue.Text -> {
                val first = (thresholds.firstOrNull() as? ScreeningValue.Text)?.value
                when (operator) {
                    ScreeningOperator.EQ -> first?.let { observed.value == it } ?: return null
                    ScreeningOperator.NE -> first?.let { observed.value != it } ?: return null
                    ScreeningOperator.IN -> thresholds.filterIsInstance<ScreeningValue.Text>().any { it.value == observed.value }
                    ScreeningOperator.NOT_IN -> thresholds.filterIsInstance<ScreeningValue.Text>().none { it.value == observed.value }
                    else -> return null
                }
            }
            is ScreeningValue.BooleanValue -> when (operator) {
                ScreeningOperator.IS_TRUE -> observed.value
                ScreeningOperator.IS_FALSE -> !observed.value
                ScreeningOperator.EQ -> (thresholds.firstOrNull() as? ScreeningValue.BooleanValue)?.value?.let { observed.value == it } ?: return null
                ScreeningOperator.NE -> (thresholds.firstOrNull() as? ScreeningValue.BooleanValue)?.value?.let { observed.value != it } ?: return null
                else -> return null
            }
        }
    }
}
