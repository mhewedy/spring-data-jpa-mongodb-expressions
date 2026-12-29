package com.github.mhewedy.expressions;

import jakarta.persistence.criteria.*;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.ManagedType;
import jakarta.persistence.metamodel.PluralAttribute;
import jakarta.persistence.metamodel.SingularAttribute;
import org.springframework.util.Assert;
import org.springframework.util.NumberUtils;

import java.time.*;
import java.time.chrono.HijrahDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import static com.github.mhewedy.expressions.Expression.*;
import static jakarta.persistence.metamodel.Attribute.PersistentAttributeType;
import static java.util.Collections.singletonList;

class ExpressionsPredicateBuilder {

    static <T> Predicate getPredicate(Root<T> root, CriteriaQuery<?> query, CriteriaBuilder cb, Expressions expressions) {
        Assert.notNull(expressions, "expressions must not be null!");

        List<Predicate> predicates = getPredicates(query, cb,
                root,
                root.getModel(),
                expressions.getExpressions());

        if (predicates.isEmpty()) {
            return cb.isTrue(cb.literal(true));
        }

        if (predicates.size() == 1) {
            return predicates.iterator().next();
        }

        Predicate[] array = predicates.toArray(new Predicate[0]);

        return cb.and(array);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static List<Predicate> getPredicates(CriteriaQuery<?> query, CriteriaBuilder cb,
                                                 Path<?> from, ManagedType<?> type,
                                                 List<Expression> expressions) {

        List<Predicate> predicates = new ArrayList<>();

        for (Expression expression : expressions) {

            if (expression instanceof SingularExpression singularExpression) {

                final String field = extractField(singularExpression.field);
                Attribute<?, ?> attribute = getAttribute(type, field);

                if (attribute.isAssociation()) {
                    if (attribute instanceof PluralAttribute) {
                        query.distinct(true);
                    }

                    final SubField subField = extractSubField(singularExpression.field);
                    if (!subField.name.isEmpty()) {
                        final SingularExpression subExpression =
                                new SingularExpression(subField.name, singularExpression.operator, singularExpression.value);
                        predicates.addAll(
                                getPredicates(query, cb,
                                        reuseOrCreateJoin((From<?, ?>) from, attribute, field, subField.joinType),
                                        extractSubFieldType(attribute),
                                        singletonList(subExpression)
                                )
                        );
                        continue;
                    }
                }

                Path exprPath = from.get((SingularAttribute) attribute);

                if (PersistentAttributeType.EMBEDDED == attribute.getPersistentAttributeType()) {
                    final SubField subField = extractSubField(singularExpression.field);
                    // Handle nested embeddables recursively
                    String[] nestedFields = subField.name.split("\\.");
                    ManagedType<?> currentType = extractSubFieldType(attribute);
                    
                    for (String nestedField : nestedFields) {
                        attribute = currentType.getAttribute(nestedField);
                        exprPath = exprPath.get((SingularAttribute) attribute);
                        
                        if (PersistentAttributeType.EMBEDDED == attribute.getPersistentAttributeType()) {
                            currentType = extractSubFieldType(attribute);
                        }
                    }
                }

                Object attributeValue = convertValueToAttributeType(singularExpression.value, attribute.getJavaType());
                Predicate predicate;

                switch (singularExpression.operator) {
                    // equality
                    case $eq:
                        if (attributeValue == null) {
                            predicate = cb.isNull(exprPath);
                        } else {
                            predicate = cb.equal(exprPath, attributeValue);
                        }
                        break;
                    case $ieq:
                        predicate = cb.equal(cb.lower(exprPath), ((String) attributeValue).toLowerCase());
                        break;
                    case $ne:
                        if (attributeValue == null) {
                            predicate = cb.isNotNull(exprPath);
                        } else {
                            predicate = cb.notEqual(exprPath, attributeValue);
                        }
                        break;

                    // comparison
                    case $gt:
                        if (Number.class.isAssignableFrom(attribute.getJavaType())) {
                            predicate = cb.gt(exprPath, (Number) attributeValue);
                        } else if (Comparable.class.isAssignableFrom(attribute.getJavaType())) {
                            predicate = cb.greaterThan(exprPath, (Comparable) attributeValue);
                        } else {
                            throw new IllegalArgumentException("field should be Number or Comparable: " + singularExpression);
                        }
                        break;
                    case $gte:
                        if (Number.class.isAssignableFrom(attribute.getJavaType())) {
                            predicate = cb.ge(exprPath, (Number) attributeValue);
                        } else if (Comparable.class.isAssignableFrom(attribute.getJavaType())) {
                            predicate = cb.greaterThanOrEqualTo(exprPath, (Comparable) attributeValue);
                        } else {
                            throw new IllegalArgumentException("field should be Number or Comparable: " + singularExpression);
                        }
                        break;
                    case $lt:
                        if (Number.class.isAssignableFrom(attribute.getJavaType())) {
                            predicate = cb.lt(exprPath, (Number) attributeValue);
                        } else if (Comparable.class.isAssignableFrom(attribute.getJavaType())) {
                            predicate = cb.lessThan(exprPath, (Comparable) attributeValue);
                        } else {
                            throw new IllegalArgumentException("field should be Number or Comparable: " + singularExpression);
                        }
                        break;
                    case $lte:
                        if (Number.class.isAssignableFrom(attribute.getJavaType())) {
                            predicate = cb.le(exprPath, (Number) attributeValue);
                        } else if (Comparable.class.isAssignableFrom(attribute.getJavaType())) {
                            predicate = cb.lessThanOrEqualTo(exprPath, (Comparable) attributeValue);
                        } else {
                            throw new IllegalArgumentException("field should be Number or Comparable: " + singularExpression);
                        }
                        break;
                    // like
                    case $start:
                        predicate = cb.like(exprPath.as(String.class), attributeValue + "%");
                        break;
                    case $end:
                        predicate = cb.like(exprPath.as(String.class), "%" + attributeValue);
                        break;
                    case $contains:
                        predicate = cb.like(exprPath.as(String.class), "%" + attributeValue + "%");
                        break;
                    case $istart:
                        predicate = cb.like(cb.lower(exprPath.as(String.class)), attributeValue.toString().toLowerCase() + "%");
                        break;
                    case $iend:
                        predicate = cb.like(cb.lower(exprPath.as(String.class)), "%" + attributeValue.toString().toLowerCase());
                        break;
                    case $icontains:
                        predicate = cb.like(cb.lower(exprPath.as(String.class)), "%" + attributeValue.toString().toLowerCase() + "%");
                        break;
                    default:
                        throw new IllegalStateException("Unexpected value: " + singularExpression);
                }

                predicates.add(predicate);

            } else if (expression instanceof ListExpression listExpression) {

                final String field = extractField(listExpression.field);
                Attribute<?, ?> attribute = getAttribute(type, field);

                if (attribute.isAssociation()) {
                    if (attribute instanceof PluralAttribute) {
                        query.distinct(true);
                    }

                    final SubField subField = extractSubField(listExpression.field);
                    if (!subField.name.isEmpty()) {
                        final ListExpression subExpression =
                                new ListExpression(subField.name, listExpression.operator, listExpression.values);
                        predicates.addAll(
                                getPredicates(query, cb,
                                        reuseOrCreateJoin((From<?, ?>) from, attribute, field, subField.joinType),
                                        extractSubFieldType(attribute),
                                        singletonList(subExpression)
                                )
                        );
                        continue;
                    }
                }

                Path exprPath = from.get((SingularAttribute) attribute);

                if (PersistentAttributeType.EMBEDDED == attribute.getPersistentAttributeType()) {
                    final SubField subField = extractSubField(listExpression.field);
                    // Handle nested embeddables recursively
                    String[] nestedFields = subField.name.split("\\.");
                    ManagedType<?> currentType = extractSubFieldType(attribute);
                    
                    for (String nestedField : nestedFields) {
                        attribute = currentType.getAttribute(nestedField);
                        exprPath = exprPath.get((SingularAttribute) attribute);
                        
                        if (PersistentAttributeType.EMBEDDED == attribute.getPersistentAttributeType()) {
                            currentType = extractSubFieldType(attribute);
                        }
                    }
                }

                Class<?> javaType = attribute.getJavaType();
                CriteriaBuilder.In<Object> in = cb.in(exprPath);
                for (Object value : listExpression.values) {
                    if (value == null) {
                        // Let the IN expression supply the type. Hibernate treats enum classes as managed types here.
                        in.value(cb.nullLiteral(Object.class));
                    } else {
                        in.value(convertListElementToAttributeType(value, javaType));
                    }
                }

                Predicate predicate;
                switch (listExpression.operator) {
                    case $in:
                        predicate = in;
                        break;
                    case $nin:
                        predicate = cb.not(in);
                        break;
                    default:
                        throw new IllegalStateException("Unexpected value: " + listExpression);
                }
                predicates.add(predicate);

            } else if (expression instanceof OrExpression orExpression) {
                // A true branch makes the whole OR true. Building the other branches could
                // introduce inner joins and exclude rows with a missing association.
                if (isAlwaysTrue(orExpression)) {
                    predicates.add(cb.conjunction());
                    continue;
                }
                predicates.add(cb.or(
                        getPredicates(query, cb, from, type,
                                orExpression.expressions).toArray(new Predicate[0])
                ));

            } else if (expression instanceof AndExpression) {
                predicates.add(cb.and(
                        getPredicates(query, cb, from, type,
                                ((AndExpression) expression).expressions).toArray(new Predicate[0])
                ));
            }
        }

        return predicates;
    }

    private static boolean isAlwaysTrue(Expression expression) {
        // An empty AND matches every row, while an empty OR matches none.
        if (expression instanceof AndExpression andExpression) {
            return andExpression.expressions.stream().allMatch(ExpressionsPredicateBuilder::isAlwaysTrue);
        }
        return expression instanceof OrExpression orExpression &&
                orExpression.expressions.stream().anyMatch(ExpressionsPredicateBuilder::isAlwaysTrue);
    }

    private static Attribute<?, ?> getAttribute(ManagedType<?> type, String field) {
        try {
            return type.getAttribute(field);
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException(
                    String.format(
                            "Unable to locate attribute with the given name [%s] on this ManagedType [%s]," +
                                    " Are you sure this ManagedType or one of its ancestors contains such attribute?",
                            field,
                            type.getJavaType().getName()
                    )
            );
        }
    }

    private static Path<?> reuseOrCreateJoin(From<?, ?> from, Attribute<?, ?> attribute, String field, JoinType joinType) {
        return from.getJoins().stream()
                .filter(it -> it.getAttribute() == attribute)
                .findFirst()
                .orElseGet(() -> from.join(field, joinType));
    }

    @SuppressWarnings({"rawtypes"})
    private static ManagedType<?> extractSubFieldType(Attribute<?, ?> attribute) {
        return (ManagedType<?>) (attribute.isCollection() ? ((PluralAttribute) attribute).getElementType() :
                (((SingularAttribute) attribute).getType()));
    }

    private static String extractField(String field) {
        return field.contains(".") ? field.split("\\.")[0]
                .replaceAll("^[<>]+", "")   // remove '<' and '>' at start (left/right join indicators)
                .replaceAll("\\?$", "")     // remove '?' at end (left join indicators - optional chaining operator)
                : field;
    }

    private static SubField extractSubField(String field) {
        //if field is "abc.efg.xyz", then mainField=>"abc" and subField => "efg.xyz", so to support n-level association
        String mainField = Arrays.stream(field.split("\\.")).limit(1).collect(Collectors.joining("."));
        String subField = Arrays.stream(field.split("\\.")).skip(1).collect(Collectors.joining("."));

        JoinType joinType = mainField.startsWith("<") || mainField.endsWith("?") ? JoinType.LEFT // <abc or abc?
                : mainField.startsWith(">") ? JoinType.RIGHT // >abc
                : JoinType.INNER;   // abc
        return new SubField(subField, joinType);
    }

    private record SubField(String name, JoinType joinType) {
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static Object convertValueToAttributeType(Object value, Class javaType) {
        if (value == null) {
            return null;
        }
        if (javaType.equals(LocalDate.class)) {
            return LocalDate.parse((CharSequence) value);
        }
        if (javaType.equals(Instant.class)) {
            return Instant.parse((CharSequence) value);
        }
        if (javaType.equals(LocalDateTime.class)) {
            return LocalDateTime.parse((CharSequence) value);
        }
        if (javaType.equals(OffsetDateTime.class)) {
            return OffsetDateTime.parse((CharSequence) value);
        }
        if (javaType.equals(ZonedDateTime.class)) {
            return ZonedDateTime.parse((CharSequence) value);
        }
        if (javaType.equals(HijrahDate.class)) {
            return DateTimeUtil.parseHijrah((String) value);
        }
        if (javaType.isEnum()) {
            if (Number.class.isAssignableFrom(value.getClass())) {
                return javaType.getEnumConstants()[((Number) value).intValue()];
            } else if (String.class.isAssignableFrom(value.getClass())) {
                return Enum.valueOf(javaType, (String) value);
            } else {
                return Enum.valueOf(javaType, ((Enum<?>) value).name());
            }
        }
        if (javaType.equals(UUID.class)) {
            return UUID.fromString((String) value);
        }

        // strings and numeric types don't need  conversion
        return value;
    }

    private static Object convertListElementToAttributeType(Object value, Class<?> javaType) {
        if (javaType.isInstance(value)) {
            return value;
        }
        if (value instanceof Integer integer) {
            if (javaType.equals(Short.class)) {
                return NumberUtils.convertNumberToTargetClass(integer, Short.class);
            }
            if (javaType.equals(Long.class)) {
                return integer.longValue();
            }
            if (javaType.equals(Byte.class)) {
                return NumberUtils.convertNumberToTargetClass(integer, Byte.class);
            }
        }
        if (value instanceof Number number) {
            if (javaType.equals(Double.class)) {
                return number.doubleValue();
            }
            if (javaType.equals(Float.class)) {
                return number.floatValue();
            }
        }
        return convertValueToAttributeType(value, javaType);
    }
}
