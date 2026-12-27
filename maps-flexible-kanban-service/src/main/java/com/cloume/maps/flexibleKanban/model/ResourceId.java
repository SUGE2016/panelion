package com.cloume.maps.flexibleKanban.model;

import static java.lang.annotation.ElementType.FIELD;
import static java.lang.annotation.RetentionPolicy.RUNTIME;

import cn.hutool.core.util.IdUtil;

import org.hibernate.annotations.IdGeneratorType;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.generator.BeforeExecutionGenerator;
import org.hibernate.generator.EventType;
import org.hibernate.generator.EventTypeSets;

import java.lang.annotation.Retention;
import java.lang.annotation.Target;
import java.util.EnumSet;

/** Existing panel lists and published resource references use 32 lowercase hex digits. */
@IdGeneratorType(ResourceId.Generator.class)
@Retention(RUNTIME)
@Target(FIELD)
public @interface ResourceId {
    final class Generator implements BeforeExecutionGenerator {
        @Override
        public EnumSet<EventType> getEventTypes() {
            return EventTypeSets.INSERT_ONLY;
        }

        @Override
        public String generate(
                SharedSessionContractImplementor session,
                Object owner,
                Object currentValue,
                EventType eventType) {
            return IdUtil.simpleUUID();
        }
    }
}
