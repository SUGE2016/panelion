package com.cloume.maps.flexibleKanban.model;

import lombok.Data;

import jakarta.persistence.Entity;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/6/30-17:34
 */
@Entity
@Data
@lombok.EqualsAndHashCode(callSuper = false)
public class WidgetGroup extends BaseResource{

    /**
     * 文字描述
     */
    private String name;

    /**
     * 文字描述
     */
    private String comment;

}
