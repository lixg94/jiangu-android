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

    @Test fun rejectsOperatorThatDoesNotMatchFieldType() {
        val textField = ScreeningFieldDefinition(
            "security.name", ScreeningValueType.TEXT, "text",
            setOf(ScreeningOperator.EQ, ScreeningOperator.GT), available = true
        )
        val invalid = ScreeningCondition(
            UUID.randomUUID(), textField.id, ScreeningOperator.GT,
            listOf(ScreeningValue.Text("银行"))
        )
        val errors = ScreeningRuleValidator.validate(
            definition(ScreeningGroupOperator.ALL, listOf(invalid)),
            mapOf(textField.id to textField)
        )
        assertTrue(errors.any { it.contains("操作符与字段类型不兼容") })
    }

    @Test fun rejectsDuplicateSetThresholds() {
        val textField = ScreeningFieldDefinition(
            "security.board", ScreeningValueType.TEXT, "text",
            setOf(ScreeningOperator.IN, ScreeningOperator.NOT_IN), available = true
        )
        val invalid = ScreeningCondition(
            UUID.randomUUID(), textField.id, ScreeningOperator.IN,
            listOf(ScreeningValue.Text("主板"), ScreeningValue.Text("主板"))
        )
        val errors = ScreeningRuleValidator.validate(
            definition(ScreeningGroupOperator.ALL, listOf(invalid)),
            mapOf(textField.id to textField)
        )
        assertTrue(errors.any { it.contains("集合阈值不能重复") })
    }

    @Test fun observedValueTypeMismatchIsUnknown() {
        val condition = condition()
        val wrongType = observation(value = ScreeningValue.Text("not-a-number"))
        val result = ScreeningEvaluator.evaluate(
            securityId, definition(ScreeningGroupOperator.ALL, listOf(condition)),
            catalogue, mapOf(field.id to wrongType)
        )
        assertEquals(ScreeningOutcome.UNKNOWN, result.outcome)
        assertEquals("VALUE_TYPE_MISMATCH", result.conditions.single().reasonCode)
    }

    @Test fun allAndAnyTruthTablesCoverEveryThreeValuedPair() {
        val secondField = field.copy(id = "price.turnover_bps")
        val fullCatalogue = mapOf(field.id to field, secondField.id to secondField)
        val firstCondition = ScreeningCondition(
            UUID.randomUUID(), field.id, ScreeningOperator.GT,
            listOf(ScreeningValue.Number(BigDecimal("100")))
        )
        val secondCondition = ScreeningCondition(
            UUID.randomUUID(), secondField.id, ScreeningOperator.GT,
            listOf(ScreeningValue.Number(BigDecimal("100")))
        )
        fun observationFor(outcome: ScreeningOutcome): ScreeningObservedValue? = when (outcome) {
            ScreeningOutcome.PASS -> observation(value = ScreeningValue.Number(BigDecimal("120")))
            ScreeningOutcome.FAIL -> observation(value = ScreeningValue.Number(BigDecimal("80")))
            ScreeningOutcome.UNKNOWN -> null
        }
        fun evaluate(
            group: ScreeningGroupOperator,
            first: ScreeningOutcome,
            second: ScreeningOutcome
        ) = ScreeningEvaluator.evaluate(
            securityId,
            definition(group, listOf(firstCondition, secondCondition)),
            fullCatalogue,
            buildMap {
                observationFor(first)?.let { put(field.id, it) }
                observationFor(second)?.let { put(secondField.id, it) }
            }
        ).outcome

        val cases = listOf(
            Triple(ScreeningOutcome.PASS, ScreeningOutcome.PASS, ScreeningOutcome.PASS to ScreeningOutcome.PASS),
            Triple(ScreeningOutcome.PASS, ScreeningOutcome.FAIL, ScreeningOutcome.FAIL to ScreeningOutcome.PASS),
            Triple(ScreeningOutcome.PASS, ScreeningOutcome.UNKNOWN, ScreeningOutcome.UNKNOWN to ScreeningOutcome.PASS),
            Triple(ScreeningOutcome.FAIL, ScreeningOutcome.PASS, ScreeningOutcome.FAIL to ScreeningOutcome.PASS),
            Triple(ScreeningOutcome.FAIL, ScreeningOutcome.FAIL, ScreeningOutcome.FAIL to ScreeningOutcome.FAIL),
            Triple(ScreeningOutcome.FAIL, ScreeningOutcome.UNKNOWN, ScreeningOutcome.FAIL to ScreeningOutcome.UNKNOWN),
            Triple(ScreeningOutcome.UNKNOWN, ScreeningOutcome.PASS, ScreeningOutcome.UNKNOWN to ScreeningOutcome.PASS),
            Triple(ScreeningOutcome.UNKNOWN, ScreeningOutcome.FAIL, ScreeningOutcome.FAIL to ScreeningOutcome.UNKNOWN),
            Triple(ScreeningOutcome.UNKNOWN, ScreeningOutcome.UNKNOWN, ScreeningOutcome.UNKNOWN to ScreeningOutcome.UNKNOWN)
        )
        cases.forEach { (first, second, expected) ->
            assertEquals("ALL: $first + $second", expected.first, evaluate(ScreeningGroupOperator.ALL, first, second))
            assertEquals("ANY: $first + $second", expected.second, evaluate(ScreeningGroupOperator.ANY, first, second))
        }
    }

    @Test fun repeatedEvaluationOfSameSnapshotIsDeterministic() {
        val condition = condition()
        val rule = definition(ScreeningGroupOperator.ALL, listOf(condition))
        val snapshot = mapOf(field.id to observation())
        val first = ScreeningEvaluator.evaluate(securityId, rule, catalogue, snapshot)
        val second = ScreeningEvaluator.evaluate(securityId, rule, catalogue, snapshot)
        assertEquals(first, second)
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
