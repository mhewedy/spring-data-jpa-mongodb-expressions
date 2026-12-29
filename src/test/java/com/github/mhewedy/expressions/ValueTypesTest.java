package com.github.mhewedy.expressions;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.mhewedy.expressions.model.Sample;
import com.github.mhewedy.expressions.model.Status;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.EmbeddedDatabaseConnection;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ContextConfiguration;

import java.math.BigDecimal;
import java.time.*;
import java.time.chrono.HijrahDate;
import java.util.List;
import java.util.UUID;

import static com.github.mhewedy.expressions.ExpressionsRepositoryImplTest.loadResourceJsonFile;
import static com.github.mhewedy.expressions.Operator.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

@DataJpaTest
@ContextConfiguration(classes = {JpaRepositoriesAutoConfiguration.class, DataSourceAutoConfiguration.class})
@EntityScan("com.github.mhewedy.expressions")
@EnableJpaRepositories(repositoryBaseClass = ExpressionsRepositoryImpl.class, basePackages = "com.github.mhewedy.expressions")
@AutoConfigureTestDatabase(connection = EmbeddedDatabaseConnection.H2)
class ValueTypesTest {

    private static final UUID BIG_UUID = UUID.fromString("00000000-0000-0000-0000-000000000002");

    @Autowired
    private SampleRepository sampleRepository;

    @BeforeEach
    void setup() {
        sampleRepository.saveAll(List.of(sample("small", 1, Status.ACTIVE), sample("big", 2, Status.NOT_ACTIVE)));
    }

    private static Sample sample(String label, int n, Status status) {
        Sample sample = new Sample();
        sample.label = label;
        sample.intPrimitive = n;
        sample.longPrimitive = n;
        sample.doublePrimitive = n + 0.5;
        sample.flag = n == 2;
        sample.byteValue = (byte) n;
        sample.shortValue = (short) n;
        sample.longValue = (long) n;
        sample.floatValue = n + 0.5f;
        sample.doubleValue = n + 0.5;
        sample.decimalValue = BigDecimal.valueOf(n);
        sample.localDate = LocalDate.of(2020 + n, 1, 1);
        sample.localDateTime = LocalDateTime.of(2020 + n, 1, 1, 10, 0);
        sample.offsetDateTime = OffsetDateTime.of(2020 + n, 1, 1, 10, 0, 0, 0, ZoneOffset.UTC);
        sample.zonedDateTime = ZonedDateTime.of(2020 + n, 1, 1, 10, 0, 0, 0, ZoneOffset.UTC);
        sample.instant = Instant.parse((2020 + n) + "-01-01T10:00:00Z");
        sample.status = status;
        sample.uuid = n == 2 ? BIG_UUID : UUID.fromString("00000000-0000-0000-0000-000000000001");
        sample.hijrahDate = HijrahDate.of(1440 + n, n, n);
        return sample;
    }

    private List<String> search(String json) throws Exception {
        Expressions expressions = new ObjectMapper().readValue(json, Expressions.class);
        return sampleRepository.findAll(expressions).stream().map(it -> it.label).toList();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{'byteValue': {'$in': [2]}}",
            "{'shortValue': {'$in': [2]}}",
            "{'longValue': {'$in': [2]}}",
            "{'byteValue': {'$nin': [1]}}",
            "{'decimalValue': {'$in': [2]}}",
            "{'intPrimitive': {'$in': [2]}}",
            "{'longPrimitive': {'$in': [2]}}",
            "{'status': {'$in': ['NOT_ACTIVE']}}",
            "{'status': {'$nin': ['ACTIVE']}}",
            "{'localDate': {'$in': ['2022-01-01']}}",
            "{'longValue': 2}",
            "{'floatValue': 2.5}",
            "{'decimalValue': {'$gt': 1}}",
            "{'longValue': {'$gte': 2}}",
            "{'doubleValue': {'$gt': 2.0}}",
            "{'localDate': {'$gt': '2021-06-01'}}",
            "{'localDate': '2022-01-01'}",
            "{'localDateTime': {'$gt': '2021-06-01T00:00:00'}}",
            "{'offsetDateTime': {'$gt': '2021-06-01T00:00:00Z'}}",
            "{'zonedDateTime': {'$gt': '2021-06-01T00:00:00Z'}}",
            "{'instant': {'$gt': '2021-06-01T00:00:00Z'}}",
            "{'flag': true}",
            "{'intPrimitive': 2}",
    })
    void matchesOnlyTheBigSample(String json) throws Exception {
        assertThat(search(json.replace('\'', '"'))).containsExactly("big");
    }

    @Disabled("#40: comparing a primitive field throws 'field should be Number or Comparable'")
    @ParameterizedTest
    @ValueSource(strings = {
            "{'intPrimitive': {'$gt': 1}}",
            "{'longPrimitive': {'$gte': 2}}",
            "{'doublePrimitive': {'$gt': 2.0}}",
            "{'intPrimitive': {'$lt': 2}}",
            "{'longPrimitive': {'$lte': 1}}",
    })
    void comparesPrimitiveFields(String json) throws Exception {
        assertThat(search(json.replace('\'', '"'))).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{'floatValue': {'$in': [2.5]}}",
            "{'doubleValue': {'$in': [99, 2.5]}}",
    })
    void searchesDecimalNumbersUsingIn(String json) throws Exception {
        assertThat(search(json.replace('\'', '"'))).containsExactly("big");
    }

    @Test
    void searchesDoubleUsingDecimalValuesOnly() throws Exception {
        assertThat(search("{\"doubleValue\": {\"$in\": [2.5]}}")).containsExactly("big");
    }

    @Test
    void searchesLongUsingSmallAndLargeValues() throws Exception {
        assertThat(search("{\"longValue\": {\"$in\": [2, 5000000000]}}")).containsExactly("big");
    }

    @Test
    void rejectsValuesThatDoNotMatchTheFieldType() {
        assertThat(catchThrowable(() -> search("{\"localDate\": \"yesterday\"}")))
                .hasMessageContaining("yesterday");
        assertThat(catchThrowable(() -> search("{\"status\": \"UNKNOWN\"}")))
                .hasMessageContaining("UNKNOWN");
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{'localDateTime': {'$in': ['2022-01-01T10:00:00']}}",
            "{'offsetDateTime': {'$in': ['2022-01-01T10:00:00Z']}}",
            "{'zonedDateTime': {'$nin': ['2021-01-01T10:00:00Z']}}",
            "{'instant': {'$in': ['2022-01-01T10:00:00Z']}}",
            "{'instant': '2022-01-01T10:00:00Z'}",
            "{'hijrahDate': '1442-02-02'}",
            "{'hijrahDate': {'$in': ['1442-02-02']}}",
            "{'hijrahDate': {'$gt': '1441-01-01'}}",
            "{'uuid': '00000000-0000-0000-0000-000000000002'}",
            "{'uuid': {'$in': ['00000000-0000-0000-0000-000000000002']}}",
            "{'uuid': {'$ne': '00000000-0000-0000-0000-000000000001'}}",
            "{'status': 1}",
            "{'status': 'NOT_ACTIVE'}",
            "{'status': {'$in': [1]}}",
            "{'flag': {'$in': [true]}}",
            "{'byteValue': {'$gt': 1}}",
            "{'shortValue': {'$gte': 2}}",
            "{'floatValue': {'$lt': 9.0, '$gt': 2.0}}",
            "{'decimalValue': {'$in': [2.0]}}",
            "{'longValue': {'$contains': '2'}}",
            "{'longValue': {'$start': '2'}}",
            "{'longValue': {'$iend': '2'}}",
    })
    void convertsValuesToTheFieldType(String json) throws Exception {
        assertThat(search(json.replace('\'', '"'))).containsExactly("big");
    }

    @Test
    void matchesValuesBuiltWithTheJavaApi() {
        List<Expression> conditions = List.of(
                Expression.of("localDate", $eq, LocalDate.of(2022, 1, 1)),
                Expression.of("localDateTime", $gt, LocalDateTime.of(2021, 6, 1, 0, 0)),
                Expression.of("instant", $in, Instant.parse("2022-01-01T10:00:00Z"), Instant.EPOCH),
                Expression.of("hijrahDate", $eq, HijrahDate.of(1442, 2, 2)),
                Expression.of("uuid", $in, BIG_UUID, UUID.randomUUID()),
                Expression.of("status", $eq, Status.NOT_ACTIVE),
                Expression.of("status", $in, Status.NOT_ACTIVE, Status.NOT_ACTIVE),
                Expression.of("longValue", $in, 2L, 99L),
                Expression.of("byteValue", $in, (byte) 99, 2, -128, 127),
                Expression.of("shortValue", $in, (short) 99, 2, -32_768, 32_767),
                Expression.of("flag", $eq, Boolean.TRUE));

        conditions.forEach(condition -> assertThat(sampleRepository.findAll(condition.build()))
                .as(condition.toString())
                .extracting(it -> it.label).containsExactly("big"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{'uuid': 'not-a-uuid'}",
            "{'hijrahDate': '1442-02'}",
            "{'hijrahDate': '1442-13-01'}",
            "{'instant': '2022-01-01'}",
            "{'status': 9}",
            "{'longValue': 'two'}",
            "{'age': 1}",
    })
    void rejectsUnreadableValues(String json) {
        assertThatThrownBy(() -> search(json.replace('\'', '"'))).isInstanceOf(RuntimeException.class);
    }

    @Test
    void searchesEnumUsingInWithNull() throws Exception {
        assertThat(search(loadResourceJsonFile("searchesEnumUsingInWithNull"))).containsExactly("small");
    }

    @Test
    void searchesEnumUsingNotInWithNull() throws Exception {
        // SQL NOT IN with a NULL element is false for a match and unknown for every other row.
        assertThat(search(loadResourceJsonFile("searchesEnumUsingNotInWithNull"))).isEmpty();
    }

    @Test
    void rejectsNarrowingThatWouldMatchADifferentValue() {
        List<Expression> conditions = List.of(
                Expression.of("byteValue", $in, List.of((byte) 99, 258)),
                Expression.of("byteValue", $nin, List.of((byte) 99, -254)),
                Expression.of("shortValue", $in, List.of((short) 99, 65_538)),
                Expression.of("shortValue", $nin, List.of((short) 99, -65_534)));

        conditions.forEach(condition -> assertThatThrownBy(() -> sampleRepository.findAll(condition.build()))
                .as(condition.toString()).hasRootCauseInstanceOf(IllegalArgumentException.class));
    }

    @Test
    void excludesMixedNumbersUsingNotIn() {
        List<Expression> conditions = List.of(
                Expression.of("longValue", $nin, List.of(2, 5_000_000_000L)),
                Expression.of("floatValue", $nin, List.of(99, 2.5)),
                Expression.of("doubleValue", $nin, List.of(99, 2.5)));

        conditions.forEach(condition -> assertThat(sampleRepository.findAll(condition.build()))
                .as(condition.toString())
                .extracting(it -> it.label).containsExactly("small"));
    }

    @Test
    void searchesLongUsingLargeThenSmallValues() throws Exception {
        assertThat(search("{\"longValue\": {\"$in\": [5000000000, 2]}}")).containsExactly("big");
    }

    @Disabled("#44: $in with temporal varargs formats HijrahDate with toString(), which cannot be parsed back")
    @Test
    void searchesHijrahDatesUsingInFromJava() {
        var expressions = Expression.of("hijrahDate", $in, HijrahDate.of(1442, 2, 2), HijrahDate.of(1500, 1, 1)).build();

        assertThat(sampleRepository.findAll(expressions)).extracting(it -> it.label).containsExactly("big");
    }

    @Disabled("#45: a UUID passed as a single value from Java is cast to String (ClassCastException)")
    @Test
    void searchesByUuidObjectFromJava() {
        var expressions = Expression.of("uuid", $eq, BIG_UUID).build();

        assertThat(sampleRepository.findAll(expressions)).extracting(it -> it.label).containsExactly("big");
    }

    @Disabled("#43: text operators convert the searched fragment to the field type first")
    @ParameterizedTest
    @ValueSource(strings = {
            "{'status': {'$start': 'NOT'}}",
            "{'localDate': {'$start': '2022'}}",
            "{'uuid': {'$end': '0002'}}",
    })
    void searchesPartOfTextOnNonStringFields(String json) throws Exception {
        assertThat(search(json.replace('\'', '"'))).containsExactly("big");
    }

    @Disabled("#46: with debug logging on, a list of LocalDate or HijrahDate fails while being serialized for the log")
    @Test
    void searchesByListOfDateObjectsWithDebugLogging() {
        var dates = Expression.of("localDate", $in, List.of(LocalDate.of(2022, 1, 1))).build();
        var hijrahDates = Expression.of("hijrahDate", $in, List.of(HijrahDate.of(1442, 2, 2))).build();

        assertThat(sampleRepository.findAll(dates)).extracting(it -> it.label).containsExactly("big");
        assertThat(sampleRepository.findAll(hijrahDates)).extracting(it -> it.label).containsExactly("big");
    }
}
