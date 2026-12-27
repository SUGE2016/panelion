package com.cloume.maps.flexibleKanban.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.experimental.Accessors;

import jakarta.persistence.Entity;
import jakarta.persistence.Table;

@Entity
@Data
@lombok.EqualsAndHashCode(callSuper = false)
@NoArgsConstructor
@Accessors(chain = true)
@Table(name = "user_info")
public class UserInfo extends BaseResource {


    private String userName;

    //@JsonIgnore
    private String passWord;


    private String token;


    private String realName;
}
