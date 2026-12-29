package com.github.mhewedy.expressions.model;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.*;

/**
 * One field per value type that needs to be matched or converted.
 */
@Entity
public class Sample {

    @Id
    @GeneratedValue
    public Long id;
    public String label;

    public int intPrimitive;
    public long longPrimitive;
    public double doublePrimitive;
    public boolean flag;

    public Byte byteValue;
    public Short shortValue;
    public Long longValue;
    public Float floatValue;
    public Double doubleValue;
    public BigDecimal decimalValue;

    public LocalDate localDate;
    public LocalDateTime localDateTime;
    public OffsetDateTime offsetDateTime;
    public ZonedDateTime zonedDateTime;
    public Instant instant;

    public java.util.UUID uuid;
    public java.time.chrono.HijrahDate hijrahDate;

    @Enumerated(EnumType.STRING)
    public Status status;
}
