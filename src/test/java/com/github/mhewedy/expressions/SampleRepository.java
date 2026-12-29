package com.github.mhewedy.expressions;

import com.github.mhewedy.expressions.model.Sample;
import org.springframework.stereotype.Repository;

@Repository
public interface SampleRepository extends ExpressionsRepository<Sample, Long> {
}
