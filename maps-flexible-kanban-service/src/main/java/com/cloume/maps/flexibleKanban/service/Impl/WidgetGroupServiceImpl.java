package com.cloume.maps.flexibleKanban.service.Impl;

import com.cloume.maps.flexibleKanban.dao.WidgetGroupRepository;
import com.cloume.maps.flexibleKanban.model.WidgetGroup;
import com.cloume.maps.flexibleKanban.service.IWidgetGroupService;
import org.apache.commons.lang3.StringUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;

import jakarta.persistence.criteria.Predicate;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/7/1-10:04
 */
@Service
public class WidgetGroupServiceImpl implements IWidgetGroupService {

    @Autowired
    private WidgetGroupRepository widgetGroupRepository;

    @Override
    public JpaRepository<WidgetGroup, String> getRepository() {
        return widgetGroupRepository;
    }

    @Override
    public WidgetGroup create() {
        return new WidgetGroup();
    }

    @Override
    public Page<WidgetGroup> list(String name, int page, int size) {
        Sort.Order updateTimeOrder = new Sort.Order(Sort.Direction.DESC, "createdTime");
        Sort sort = Sort.by(updateTimeOrder);
        //分页
        Pageable pageable = PageRequest.of(page, size, sort);
        Specification<WidgetGroup> specification = this.buildIntentSpecifications(name);
        return widgetGroupRepository.findAll(specification, pageable);
    }

    public Specification<WidgetGroup> buildIntentSpecifications(String name) {
        return (Specification<WidgetGroup>) (root, criteriaQuery, criteriaBuilder) -> {
            Predicate predicate = criteriaBuilder.and(criteriaBuilder.equal(root.get("isRemoved"), false));
            if (StringUtils.isNotEmpty(name)) {
                predicate = criteriaBuilder.and(predicate, criteriaBuilder.like(root.get("name"), "%" + name + "%"));
            }
            return predicate;
        };
    }
}
