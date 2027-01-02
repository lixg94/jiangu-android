package cn.jiangu.app.domain

import cn.jiangu.app.domain.model.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.Instant
import java.util.UUID

class ScreeningTest {
    private val field = ScreeningFieldDefinition(
        id = "price.change_bps",
        valueType = ScreeningValueType.NUMBER,
        canonicalUnit = "bps",
        allowedOperators = setOf(
            ScreeningOperator.GT, ScreeningOperator.GTE, ScreeningOperator.BETWEEN
        ),
        available = true
    )
    private val catalogue = mapOf(field.id to field)
    private val securityId = SecurityId("SSE:600000")

    private fun condition(
        operator: ScreeningOperator = ScreeningOperator.GT,
        values: List<ScreeningValue> = listOf(ScreeningValue.Number(BigDecimal("100")))
    ) = ScreeningCondition(UUID.randomUUID(), field.id, operator, values)

    private fun definition(
        group: ScreeningGroupOperator,
        conditions: List<ScreeningCondition>
    ) = ScreeningDefinition(UUID.randomUUID(), "测试规则", 1, group, conditions)

    private fun observation(
        value: ScreeningValue = ScreeningValue.Number(BigDecimal("120")),
        unit: String = "bps",
        quality: ObservationQuality = ObservationQuality.VALID
    ) = ScreeningObservedValue(
        value, unit, "fixture", Instant.parse("2027-01-02T09:30:00Z"), quality
    )

    @Test fun validatesNumericThresholdAndRange() {
        val invalid = condition(ScreeningOperator.BETWEEN, listOf(
            ScreeningValue.Number(BigDecimal("200")),
            ScreeningValue.Number(BigDecimal("100"))
        ))
        assertTrue(ScreeningRuleValidator.validate(definition(ScreeningGroupOperator.ALL, listOf(invalid)), catalogue)
            .any { it.contains("区间下限") })
    }

    @Test fun rejectsUnavailableField() {
        val unavailable = field.copy(available = false)
        assertTrue(ScreeningRuleValidator.validate(
            definition(ScreeningGroupOperator.ALL, listOf(condition())),
            mapOf(unavailable.id to unavailable)
        ).any { it.contains("暂不可用") })
    }

    @Test fun allAndAnyUseThreeValuedLogic() {
        val pass = condition()
        val fail = condition(values = listOf(ScreeningValue.Number(BigDecimal("150"))))
        val missing = condition()
        fun run(group: ScreeningGroupOperator, conditions: List<ScreeningCondition>, values: Map<String, ScreeningObservedValue>) =
            ScreeningEvaluator.evaluate(securityId, definition(group, conditions), catalogue, values).outcome

        val twoPass = listOf(pass, condition())
        assertEquals(ScreeningOutcome.PASS, run(ScreeningGroupOperator.ALL, twoPass, mapOf(field.id to observation())))
        assertEquals(ScreeningOutcome.FAIL, run(ScreeningGroupOperator.ALL, listOf(pass, fail), mapOf(field.id to observation())))
        assertEquals(ScreeningOutcome.PASS, run(ScreeningGroupOperator.ANY, listOf(pass, missing), mapOf(field.id to observation())))
        assertEquals(ScreeningOutcome.UNKNOWN, run(ScreeningGroupOperator.ALL, listOf(pass, missing), emptyMap()))
    }

    @Test fun anyFailsOnlyWhenAllConditionsFail() {
        val first = condition(values = listOf(ScreeningValue.Number(BigDecimal("200"))))
        val second = condition(values = listOf(ScreeningValue.Number(BigDecimal("300"))))
        val result = ScreeningEvaluator.evaluate(
            securityId, definition(ScreeningGroupOperator.ANY, listOf(first, second)),
            catalogue, mapOf(field.id to observation())
        )
        assertEquals(ScreeningOutcome.FAIL, result.outcome)
    }

    @Test fun missingStaleInvalidAndUnitMismatchAreUnknown() {
        val condition = condition()
        fun outcome(value: ScreeningObservedValue?) = ScreeningEvaluator.evaluate(
            securityId, definition(ScreeningGroupOperator.ALL, listOf(condition)),
            catalogue, value?.let { mapOf(field.id to it) } ?: emptyMap()
        ).conditions.single().outcome

        assertEquals(ScreeningOutcome.UNKNOWN, outcome(null))
        assertEquals(ScreeningOutcome.UNKNOWN, outcome(observation(quality = ObservationQuality.STALE)))
        assertEquals(ScreeningOutcome.UNKNOWN, outcome(observation(quality = ObservationQuality.INVALID)))
        assertEquals(ScreeningOutcome.UNKNOWN, outcome(observation(unit = "%")))
    }

    @Test fun betweenIncludesBothBounds() {
        val condition = condition(
            ScreeningOperator.BETWEEN,
            listOf(ScreeningValue.Number(BigDecimal("120")), ScreeningValue.Number(BigDecimal("130")))
        )
        val result = ScreeningEvaluator.evaluate(
            securityId, definition(ScreeningGroupOperator.ALL, listOf(condition)),
            catalogue, mapOf(field.id to observation())
        )
        assertEquals(ScreeningOutcome.PASS, result.outcome)
    }

    @Test fun malformedRuleFailsClosedAsUnknown() {
        val condition = condition(values = emptyList())
        val result = ScreeningEvaluator.evaluate(
            securityId, definition(ScreeningGroupOperator.ALL, listOf(condition)),
            catalogue, mapOf(field.id to observation())
        )
        assertEquals(ScreeningOutcome.UNKNOWN, result.outcome)
        assertEquals("INVALID_RULE", result.conditions.single().reasonCode)
    }
}
