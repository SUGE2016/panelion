package com.cloume.maps.flexibleKanban.service;

import com.cloume.maps.flexibleKanban.model.BaseResource;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface IBaseService<T> {


    JpaRepository<T, String> getRepository();

    T create();

    default T save(T t) {
        if (t == null) {
            return null;
        }
        return getRepository().save(t);
    }

    default void delete(T t) {
        if(t == null) {
            return;
        }
        if(t instanceof BaseResource){
            ((BaseResource) t).setIsRemoved(true);
            getRepository().save(t);
        }else{
            getRepository().delete(t);
        }
    }

    default T find(String id) {
        Optional optional = getRepository().findById(id);
        if (optional != null && optional.isPresent()) {
            return (T) optional.get();
        }
        return null;
    }

}
