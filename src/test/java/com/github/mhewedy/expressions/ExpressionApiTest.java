package com.github.mhewedy.expressions;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.chrono.HijrahDate;
import java.time.temporal.Temporal;

import static com.github.mhewedy.expressions.Operator.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The Java API and the map it produces.
 */
class ExpressionApiTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    private void assertJson(Expressions actual, String expected) throws Exception {
        assertThat(objectMapper.readTree(objectMapper.writeValueAsString(actual)))
                .isEqualTo(objectMapper.readTree(expected.replace('\'', '"')));
    }

    @Test
    void buildsEachKindOfValue() throws Exception {
        assertJson(Expression.of("a", $eq, "x").build(), "{'$and': [{'a': 'x'}]}");
        assertJson(Expression.of("a", $gt, 1).build(), "{'$and': [{'a': {'$gt': 1}}]}");
        assertJson(Expression.of("a", $eq, Boolean.TRUE).build(), "{'$and': [{'a': true}]}");
        assertJson(Expression.of("a", $lt, LocalDate.of(2020, 1, 2)).build(), "{'$and': [{'a': {'$lt': '2020-01-02'}}]}");
        assertJson(Expression.of("a", $eq, HijrahDate.of(1440, 2, 3)).build(), "{'$and': [{'a': '1440-02-03'}]}");
        assertJson(Expression.of("a", $eq, (Temporal) null).build(), "{'$and': [{'a': null}]}");
        assertJson(Expression.of("a", $in, "x", "y").build(), "{'$and': [{'a': {'$in': ['x', 'y']}}]}");
        assertJson(Expression.of("a", $nin, 1, 2).build(), "{'$and': [{'a': {'$nin': [1, 2]}}]}");
    }

    @Test
    void chainsAndAndOr() throws Exception {
        assertJson(Expression.of("a", $eq, 1).and(Expression.of("b", $eq, 2)).build(),
                "{'$and': [{'$and': [{'a': 1}, {'b': 2}]}]}");
        assertJson(Expression.of("a", $eq, 1).or(Expression.of("b", $eq, 2)).build(),
                "{'$and': [{'$or': [{'a': 1}, {'b': 2}]}]}");
    }

    @Test
    void addsConditionToExistingExpressions() throws Exception {
        assertJson(new Expressions().and(Expression.of("a", $eq, 1)), "{'$and': [{'a': 1}]}");
        assertJson(Expression.of("a", $eq, 1).build().or(Expression.of("b", $eq, 2)),
                "{'$or': [{'b': 2}, {'$and': [{'a': 1}]}]}");
    }

    @Test
    void extractsFieldsFromNestedExpressions() throws Exception {
        Expressions expressions = objectMapper.readValue(
                "{\"$or\": [{\"a\": 1, \"b\": {\"$gt\": 2, \"$lt\": 5}}, {\"$and\": [{\"c\": {\"$in\": [3]}}]}]}",
                Expressions.class);

        assertThat(expressions.extractFields())
                .extracting(Expressions.Field::name, Expressions.Field::operator)
                .containsExactlyInAnyOrder(
                        org.assertj.core.groups.Tuple.tuple("a", $eq),
                        org.assertj.core.groups.Tuple.tuple("b", $gt),
                        org.assertj.core.groups.Tuple.tuple("b", $lt),
                        org.assertj.core.groups.Tuple.tuple("c", $in));
    }

    @Test
    void rejectsWrongKindOfOperator() {
        assertThatThrownBy(() -> Expression.of("a", $in, (Object) "x")).hasMessageContaining("list of values");
        assertThatThrownBy(() -> Expression.of("a", $eq, "x", "y")).hasMessageContaining("doesn't accept list");
    }

    @Test
    void rejectsInvalidHijrahDate() {
        assertThatThrownBy(() -> DateTimeUtil.parseHijrah("1440-02")).hasMessageContaining("invalid Hijrah date");
        assertThat(DateTimeUtil.parseHijrah(null)).isNull();
    }

    @Test
    void rejectsEmptyListAndMissingFieldOrOperator() {
        assertThatThrownBy(() -> Expression.of("a", $in, java.util.List.of()))
                .hasMessageContaining("values should not be empty");
        assertThatThrownBy(() -> Expression.of(null, $eq, "x")).hasMessageContaining("field must not be null");
        assertThatThrownBy(() -> Expression.of("a", null, "x")).hasMessageContaining("operator must not be null");
        assertThatThrownBy(() -> Expression.of(null, $in, "x", "y")).hasMessageContaining("field must not be null");
    }

    @Test
    void buildsListsOfBooleansObjectsAndTemporals() throws Exception {
        assertJson(Expression.of("a", $in, true, false).build(), "{'$and': [{'a': {'$in': [true, false]}}]}");
        assertJson(Expression.of("a", $in, Operator.$eq, Operator.$ne).build(),
                "{'$and': [{'a': {'$in': ['$eq', '$ne']}}]}");
        assertJson(Expression.of("a", $in, LocalDate.of(2020, 1, 2), LocalDate.of(2021, 1, 2)).build(),
                "{'$and': [{'a': {'$in': ['2020-01-02', '2021-01-02']}}]}");
    }

    @Test
    void buildsStaticAndOrWithAnyNumberOfExpressions() throws Exception {
        assertJson(Expression.and().build(), "{'$and': [{'$and': []}]}");
        assertJson(Expression.or().build(), "{'$and': [{'$or': []}]}");
    }

    @Test
    void extractsNothingFromEmptyExpressionsAndListValuesFromLists() {
        assertThat(new Expressions().extractFields()).isEmpty();
        assertThat(Expression.of("a", $in, 1, 2).build().extractFields())
                .containsExactly(new Expressions.Field("a", java.util.List.of(1, 2), $in));
    }
}
