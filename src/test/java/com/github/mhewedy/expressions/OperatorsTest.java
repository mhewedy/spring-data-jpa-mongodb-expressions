package com.github.mhewedy.expressions;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.github.mhewedy.expressions.model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.domain.EntityScan;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.jdbc.EmbeddedDatabaseConnection;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;
import org.springframework.test.context.ContextConfiguration;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import static com.github.mhewedy.expressions.Operator.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Every operator against direct, joined and embedded fields, and the ways conditions can be combined.
 */
@DataJpaTest
@ContextConfiguration(classes = {JpaRepositoriesAutoConfiguration.class, DataSourceAutoConfiguration.class})
@EntityScan("com.github.mhewedy.expressions")
@EnableJpaRepositories(repositoryBaseClass = ExpressionsRepositoryImpl.class, basePackages = "com.github.mhewedy.expressions")
@AutoConfigureTestDatabase(connection = EmbeddedDatabaseConnection.H2)
class OperatorsTest {

    @Autowired
    private EmployeeRepository employeeRepository;
    @Autowired
    private jakarta.persistence.EntityManager entityManager;

    @BeforeEach
    void setup() {
        employeeRepository.deleteAll();
        employeeRepository.saveAll(List.of(
                employee("Ali", "Hassan", 20,
                        new Department(null, "Sales", new City(null, "Riyadh")),
                        new Address("King Road", "Riyadh", new ContactInfo("111", "ali@example.com")),
                        new Task(null, "Write report", Status.ACTIVE)),
                employee("Sara", "Adel", 30,
                        new Department(null, "Support", new City(null, "Jeddah")),
                        new Address("Sea Road", "Jeddah", new ContactInfo("222", "sara@test.org")),
                        new Task(null, "Review code", Status.NOT_ACTIVE)),
                employee("Omar", "50% off", null, null, null),
                employee("Noha", "500 off", 40, null, null)
        ));
    }

    private static Employee employee(String firstName, String lastName, Integer age, Department department,
                                     Address address, Task... tasks) {
        Employee employee = new Employee();
        employee.firstName = firstName;
        employee.lastName = lastName;
        employee.name = new LingualString(firstName + " ar", firstName + " en");
        employee.age = age;
        employee.department = department;
        employee.address = address;
        employee.tasks = Arrays.asList(tasks);
        return employee;
    }

    private static Expressions json(String json) throws Exception {
        return new ObjectMapper().readValue(json.replace('\'', '"'), Expressions.class);
    }

    private List<String> search(Expressions expressions) {
        return employeeRepository.findAll(expressions).stream().map(it -> it.firstName).sorted().toList();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '^', textBlock = """
            {'firstName': {'$eq': 'Ali'}}                          | Ali
            {'firstName': {'$ne': 'Ali'}}                          | Noha,Omar,Sara
            {'firstName': {'$ieq': 'aLI'}}                         | Ali
            {'firstName': {'$start': 'Sa'}}                        | Sara
            {'firstName': {'$end': 'ar'}}                          | Omar
            {'firstName': {'$contains': 'oh'}}                     | Noha
            {'firstName': {'$istart': 'sA'}}                       | Sara
            {'firstName': {'$iend': 'AR'}}                         | Omar
            {'firstName': {'$icontains': 'OH'}}                    | Noha
            {'firstName': {'$in': ['Ali', 'Sara']}}                | Ali,Sara
            {'firstName': {'$nin': ['Ali', 'Sara']}}               | Noha,Omar
            {'age': {'$gt': 30}}                                   | Noha
            {'age': {'$gte': 30}}                                  | Noha,Sara
            {'age': {'$lt': 30}}                                   | Ali
            {'age': {'$lte': 30}}                                  | Ali,Sara
            {'age': null}                                          | Omar
            {'age': {'$ne': null}}                                 | Ali,Noha,Sara
            {'firstName': {'$gt': 'Omar'}}                         | Sara
            {'age': {'$contains': '0'}}                            | Ali,Noha,Sara
            {'department.name': {'$ieq': 'sales'}}                 | Ali
            {'department.name': {'$start': 'S'}}                   | Ali,Sara
            {'department.city.name': {'$in': ['Jeddah']}}          | Sara
            {'department.city.name': {'$nin': ['Jeddah']}}         | Ali
            {'tasks.name': {'$icontains': 'REPORT'}}               | Ali
            {'tasks.status': {'$in': ['NOT_ACTIVE']}}              | Sara
            {'name.en': {'$istart': 'ali'}}                        | Ali
            {'name.en': {'$in': ['Sara en']}}                      | Sara
            {'address.city': {'$ne': 'Riyadh'}}                    | Sara
            {'address.contactInfo.email': {'$iend': '.ORG'}}       | Sara
            {'address.contactInfo.phone': {'$nin': ['111']}}       | Sara
            {'<department.name': null}                             | Noha,Omar
            {'department?.name': null}                             | Noha,Omar
            """)
    void appliesOperator(String json, String expected) throws Exception {
        assertThat(search(json(json))).containsExactly(expected.split(","));
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '^', textBlock = """
            {}                                                                                     | Ali,Noha,Omar,Sara
            {'$and': []}                                                                           | Ali,Noha,Omar,Sara
            {'$and': [{}]}                                                                         | Ali,Noha,Omar,Sara
            {'age': {'$gte': 20, '$lt': 40}}                                                       | Ali,Sara
            {'$or': [{'firstName': 'Ali'}, {'firstName': 'Sara'}]}                                 | Ali,Sara
            {'$or': [{'firstName': 'Ali'}, {}]}                                                    | Ali,Noha,Omar,Sara
            {'firstName': 'Sara', '$or': [{}, {'firstName': 'Ali'}]}                               | Sara
            {'$or': [{}, {'department.name': 'Sales'}]}                                            | Ali,Noha,Omar,Sara
            {'firstName': 'Noha', '$or': [{'department.name': 'Sales'}, {}]}                       | Noha
            {'$or': [{'$or': [{}]}, {'department.name': 'Sales'}]}                                 | Ali,Noha,Omar,Sara
            {'$or': [{'department.name': 'Sales'}, {'$and': [{'$or': [{}, {'age': 0}]}]}]}         | Ali,Noha,Omar,Sara
            {'$or': [{'$and': [{}, {'firstName': 'Noha'}]}, {'$or': []}]}                          | Noha
            {'$or': [{'firstName': 'Ali', 'age': 99}, {'firstName': 'Sara', 'age': 30}]}           | Sara
            {'$or': [{'$and': [{'age': {'$gt': 25}}, {'age': {'$lt': 35}}]}, {'firstName': 'Ali'}]} | Ali,Sara
            {'$and': [{'$or': [{'age': 20}, {'age': 30}]}, {'firstName': {'$ne': 'Ali'}}]}         | Sara
            {'firstName': 'Ali', '$or': [{'age': 20}, {'age': 30}]}                                | Ali
            {'$OR': [{'firstName': 'Ali'}]}                                                        | Ali
            """)
    void combinesConditions(String json, String expected) throws Exception {
        assertThat(search(json(json))).containsExactly(expected.split(","));
    }

    @Test
    void emptyOrListMatchesNothing() throws Exception {
        assertThat(search(json("{'$or': []}"))).isEmpty();
    }

    @Test
    void conditionAddedWithAndKeepsAllUserFilters() throws Exception {
        Expressions expressions = json("{'age': {'$gte': 20}, 'lastName': 'Adel', 'firstName': {'$start': 'S'}}");
        expressions.and(Expression.of("department.name", $eq, "Sales"));

        assertThat(search(expressions)).isEmpty();
    }

    @Test
    void conditionAddedWithAndKeepsTheUserOr() throws Exception {
        Expressions expressions = json("{'$or': [{'firstName': 'Ali'}, {'firstName': 'Sara'}]}");
        expressions.and(Expression.or(Expression.of("age", $eq, 30), Expression.of("age", $eq, 40)));

        assertThat(search(expressions)).containsExactly("Sara");
    }

    @Test
    void conditionAddedWithOrWidensTheResult() throws Exception {
        Expressions expressions = json("{'firstName': 'Ali', 'age': 20}");
        expressions.or(Expression.of("firstName", $eq, "Noha"));

        assertThat(search(expressions)).containsExactly("Ali", "Noha");
    }

    @Test
    void specificationCanBeCombinedWithAnother() throws Exception {
        var spec = json("{'age': {'$gte': 30}}").<Employee>getSpecification()
                .and(json("{'firstName': 'Sara'}").getSpecification());

        var cb = entityManager.getCriteriaBuilder();
        var query = cb.createQuery(Employee.class);
        var root = query.from(Employee.class);
        query.select(root).where(spec.toPredicate(root, query, cb));

        assertThat(entityManager.createQuery(query).getResultList())
                .extracting(it -> it.firstName).containsExactly("Sara");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '^', textBlock = """
            {'missing': 'x'}                         | missing
            {'department.missing': 'x'}              | missing
            {'firstName': {'$regex': 'x'}}           | $regex
            {'firstName': {'$in': 'Ali'}}            | $in
            {'firstName': {'$in': []}}               | values should not be empty
            """)
    void rejectsInvalidInput(String json, String message) {
        assertThatThrownBy(() -> search(json(json))).hasMessageContaining(message);
    }

    @Disabled("#35: % and _ in a value are treated as LIKE wildcards")
    @Test
    void containsTreatsPercentAsText() throws Exception {
        assertThat(search(json("{'lastName': {'$contains': '50%'}}"))).containsExactly("Omar");
    }

    @Disabled("#36: $ieq with null throws NullPointerException")
    @Test
    void ignoreCaseEqualsNullMatchesNull() throws Exception {
        assertThat(search(json("{'department?.name': {'$ieq': null}}"))).containsExactly("Noha", "Omar");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '^', textBlock = """
            {'>department.name': 'Sales'}                                             | Ali
            {'department?.name': {'$in': ['Sales', 'Support']}}                       | Ali,Sara
            {'<department.city?.name': 'Riyadh'}                                      | Ali
            {'tasks?.name': null}                                                     | Noha,Omar
            {'tasks.name': {'$ne': 'Write report'}}                                   | Sara
            {'tasks.name': {'$in': ['Write report']}, 'tasks.status': 'ACTIVE'}       | Ali
            {'$or': [{'department.name': 'Sales'}, {'department.name': 'Support'}]}   | Ali,Sara
            {'address.city': {'$in': ['Jeddah', 'Riyadh']}}                           | Ali,Sara
            {'address.contactInfo.phone': '111'}                                      | Ali
            {'name.ar': {'$end': ' ar'}, 'age': {'$lt': 25}}                          | Ali
            """)
    void appliesOperatorOnJoinedAndEmbeddedFields(String json, String expected) throws Exception {
        assertThat(search(json(json))).containsExactly(expected.split(","));
    }

    @Test
    void joinOnCollectionDoesNotDuplicateRowsWhenCountingOrPaging() throws Exception {
        employeeRepository.save(employee("Huda", "Nabil", 50, null, null,
                new Task(null, "Plan", Status.ACTIVE), new Task(null, "Plan", Status.ACTIVE)));
        Expressions expressions = json("{'tasks.name': 'Plan'}");

        assertThat(search(expressions)).containsExactly("Huda");
        assertThat(employeeRepository.count(expressions)).isEqualTo(1);
        assertThat(employeeRepository.findAll(expressions, PageRequest.of(0, 1)).getTotalElements()).isEqualTo(1);
    }

    @Test
    void sortsAndPagesFilteredResults() throws Exception {
        Expressions expressions = json("{'age': {'$ne': null}}");
        Sort sort = Sort.by("age").descending();

        assertThat(employeeRepository.findAll(expressions, sort))
                .extracting(it -> it.firstName).containsExactly("Noha", "Sara", "Ali");

        var page = employeeRepository.findAll(expressions, PageRequest.of(1, 2, sort));
        assertThat(page.getContent()).extracting(it -> it.firstName).containsExactly("Ali");
        assertThat(page.getTotalElements()).isEqualTo(3);
        assertThat(employeeRepository.count(expressions)).isEqualTo(3);
    }

    @Test
    void conditionAddedWithAndCannotBeBypassedByTheUserOr() throws Exception {
        Expressions expressions = json("{'$or': [{'firstName': 'Ali'}, {'age': {'$ne': null}}]}");
        expressions.and(Expression.of("firstName", $eq, "Sara"));

        assertThat(search(expressions)).containsExactly("Sara");
    }

    @Test
    void conditionAddedToEmptyFilterIsTheOnlyCondition() {
        assertThat(search(new Expressions().and(Expression.of("firstName", $eq, "Ali")))).containsExactly("Ali");
        assertThat(search(new Expressions().or(Expression.of("firstName", $eq, "Ali")))).containsExactly("Ali");
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', quoteCharacter = '^', textBlock = """
            {'address.missing': 'x'}                  | missing
            {'address.contactInfo.missing': {'$in': ['x']}} | missing
            {'tasks.missing': 'x'}                    | missing
            {'$or': [{'missing': 'x'}]}               | missing
            {'firstName': {'$nin': 'Ali'}}            | $nin
            """)
    void rejectsUnknownFieldsAndWrongValueShapes(String json, String message) {
        assertThatThrownBy(() -> search(json(json))).hasMessageContaining(message);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{'age': {}}",
            "{'$or': {'firstName': 'Ali'}}",
            "{'$and': 'x'}",
    })
    void rejectsMalformedStructure(String json) {
        assertThatThrownBy(() -> search(json(json))).isInstanceOf(RuntimeException.class);
    }

    @Test
    void emptyConditionInsideOrMatchesEverything() throws Exception {
        assertThat(search(json("{'$or': [{}]}"))).containsExactly("Ali", "Noha", "Omar", "Sara");
    }

    @Disabled("#35: % and _ in a value are treated as LIKE wildcards")
    @Test
    void startTreatsUnderscoreAsText() throws Exception {
        assertThat(search(json("{'firstName': {'$start': '_li'}}"))).isEmpty();
    }

    @Test
    void inListMayContainNull() throws Exception {
        assertThat(search(json("{'firstName': {'$in': [null, 'Ali']}}"))).containsExactly("Ali");
    }

    @Disabled("#39: case-insensitive operators lower-case the value with the default locale")
    @Test
    void ignoreCaseDoesNotDependOnDefaultLocale() throws Exception {
        Locale original = Locale.getDefault();
        try {
            Locale.setDefault(Locale.forLanguageTag("tr-TR"));
            assertThat(search(json("{'firstName': {'$ieq': 'ALI'}}"))).containsExactly("Ali");
        } finally {
            Locale.setDefault(original);
        }
    }
}
