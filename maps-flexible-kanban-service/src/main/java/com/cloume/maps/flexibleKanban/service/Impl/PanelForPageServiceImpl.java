package com.cloume.maps.flexibleKanban.service.Impl;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONArray;
import com.alibaba.fastjson.JSONObject;
import com.cloume.maps.flexibleKanban.dao.PanelForPageClientRepository;
import com.cloume.maps.flexibleKanban.dao.PanelForPageRepository;
import com.cloume.maps.flexibleKanban.dao.PanelWidgetRelationClientRepository;
import com.cloume.maps.flexibleKanban.model.PanelForPage;
import com.cloume.maps.flexibleKanban.model.PanelWidgetRelation;
import com.cloume.maps.flexibleKanban.model.Widget;
import com.cloume.maps.flexibleKanban.model.client.PanelForPageClient;
import com.cloume.maps.flexibleKanban.model.view.PanelForPageView;
import com.cloume.maps.flexibleKanban.model.view.WidgetView;
import com.cloume.maps.flexibleKanban.model.client.PanelWidgetRelationClient;
import com.cloume.maps.flexibleKanban.service.IPanelForPageService;
import com.cloume.maps.flexibleKanban.service.IPanelWidgetRelationService;
import com.cloume.maps.flexibleKanban.service.IWidgetService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * @author yjc
 * @Description TODO
 * @date 2022/5/20-15:33
 */
@Service
public class PanelForPageServiceImpl implements IPanelForPageService {

    @Autowired
    private PanelForPageRepository panelForPageRepository;

    @Autowired
    private PanelForPageClientRepository panelForPageClientRepository;

    @Autowired
    private IPanelWidgetRelationService panelWidgetRelationService;

    @Autowired
    private PanelWidgetRelationClientRepository panelWidgetRelationClientRepository;

    @Autowired
    private IWidgetService widgetService;


    @Override
    public JpaRepository<PanelForPage, String> getRepository() {
        return panelForPageRepository;
    }

    @Override
    public PanelForPage create() {
        return new PanelForPage();
    }


    @Override
    public List<PanelForPageView> findListByPageId(String id) {
        List<PanelForPage> PanelForPageList = panelForPageRepository.findAllByPageIdAndIsRemovedFalse(id);
        List<PanelForPageView> newList = new ArrayList<>();
        for (PanelForPage panel : PanelForPageList) {
            PanelForPageView panelForPageView = toView(panel);
            newList.add(panelForPageView);
        }
        return newList;
    }

    @Override
    public PanelForPageView findTreeByPageId(String id) {
        PanelForPage panel = panelForPageRepository.findTopByPageIdAndParentCodeIsNullAndIsRemovedFalse(id);
        return getTree(panel);
    }

    @Override
    public List<PanelForPage> findDeletedListByPageId(String pageId) {
        return panelForPageRepository.findAllByPageIdAndIsRemovedTrue(pageId);
    }

    @Override
    public List<PanelForPageView> findListByPageIdVo(String id) {
        List<PanelForPageClient> PanelForPageList = panelForPageClientRepository.findAllByPageIdAndIsRemovedFalse(id);
        List<PanelForPageView> newList = new ArrayList<>();
        for (PanelForPageClient panelvo : PanelForPageList) {
            PanelForPageView panelForPageView = toViewVo(panelvo);
            newList.add(panelForPageView);
        }
        return newList;
    }



    private PanelForPageView getTree(PanelForPage panel) {
        if (panel == null) {
            return null;
        }
        PanelForPageView panelForPageView = toView(panel);
        List<PanelForPage> panels = panelForPageRepository.findAllByParentCodeAndPageIdAndIsRemovedFalseOrderByChildrenOrderAsc(panel.getCode(), panel.getPageId());
        if (!CollectionUtils.isEmpty(panels)) {
            JSONArray jsonArray = new JSONArray();
            for (PanelForPage panel1 : panels) {
                jsonArray.add(getTree(panel1));
            }
            panelForPageView.setChildren(jsonArray);
        }
        return panelForPageView;
    }

    private JSONArray getComponents(PanelForPage panel) {
        JSONArray result = new JSONArray();
        List<String> componentIds = new ArrayList<>(Arrays.asList(panel.getComponentIds().split(",")));
        for (String id : componentIds) {
            if (!StringUtils.isEmpty(id)) {
                PanelWidgetRelation panelWidgetRelation = panelWidgetRelationService.find(id);
                JSONObject jsonObject = JSON.parseObject(panelWidgetRelation.getDataString());
                Widget widget = widgetService.find(panelWidgetRelation.getWidgetId());
                WidgetView newWidget = widgetService.toView(widget);
                newWidget.setId(id);
                //拿取name值
                newWidget.setName(panelWidgetRelation.getWidgetName());
                result.add(mergeRelationData(widget, newWidget, jsonObject));
            }
        }
        return result;
    }

    private PanelForPageView toView(PanelForPage panel) {
        PanelForPageView panelForPageView = new PanelForPageView();
        panelForPageView.setCode(panel.getCode());
        panelForPageView.setName(panel.getName());
        panelForPageView.setChildrenOrder(panel.getChildrenOrder());
        panelForPageView.setPageId(panel.getPageId());
        panelForPageView.setParentCode(panel.getParentCode());
        panelForPageView.setStyles(JSON.parseObject(panel.getStylesString()));
        panelForPageView.setId(panel.getId());
        panelForPageView.setRoutedEvent(JSON.parseObject(panel.getRoutedEventString()));
        panelForPageView.setComponents(getComponents(panel));
        panelForPageView.setIsRemoved(panel.getIsRemoved());
        panelForPageView.setCreatedTime(panel.getCreatedTime());
        panelForPageView.setLastUpdateTime(panel.getLastUpdateTime());
        panelForPageView.setExtensions(panel.getExtensions());
        return panelForPageView;
    }




    @Override
    public PanelForPageView findTreeByPageIdVo(String id) {
        PanelForPageClient panelForPageClient = panelForPageClientRepository.findTopByPageIdAndParentCodeIsNullAndIsRemovedFalse(id);
        return getTreeVo(panelForPageClient);
    }

    private PanelForPageView getTreeVo(PanelForPageClient panelForPageClient) {
        if (panelForPageClient == null) {
            return null;
        }
        PanelForPageView panelForPageView = toViewVo(panelForPageClient);
        List<PanelForPageClient> panelForPageClients = panelForPageClientRepository.findAllByParentCodeAndPageIdAndIsRemovedFalseOrderByChildrenOrderAsc(panelForPageClient.getCode(), panelForPageClient.getPageId());
        if (!CollectionUtils.isEmpty(panelForPageClients)) {
            JSONArray jsonArray = new JSONArray();
            for (PanelForPageClient panelForPage : panelForPageClients) {
                jsonArray.add(getTreeVo(panelForPage));
            }
            panelForPageView.setChildren(jsonArray);
        }
        return panelForPageView;
    }

    private PanelForPageView toViewVo(PanelForPageClient panelForPageClient) {
        PanelForPageView panelForPageView = new PanelForPageView();
        panelForPageView.setCode(panelForPageClient.getCode());
        panelForPageView.setName(panelForPageClient.getName());
        panelForPageView.setChildrenOrder(panelForPageClient.getChildrenOrder());
        panelForPageView.setPageId(panelForPageClient.getPageId());
        panelForPageView.setParentCode(panelForPageClient.getParentCode());
        panelForPageView.setStyles(JSON.parseObject(panelForPageClient.getStylesString()));
        panelForPageView.setId(panelForPageClient.getId());
        panelForPageView.setRoutedEvent(JSON.parseObject(panelForPageClient.getRoutedEventString()));
        panelForPageView.setComponents(getComponentsVo(panelForPageClient));
        panelForPageView.setIsRemoved(panelForPageClient.getIsRemoved());
        panelForPageView.setCreatedTime(panelForPageClient.getCreatedTime());
        panelForPageView.setLastUpdateTime(panelForPageClient.getLastUpdateTime());
        panelForPageView.setExtensions(panelForPageClient.getExtensions());
        return panelForPageView;
    }

    private JSONArray getComponentsVo(PanelForPageClient panelForPageClient) {
        JSONArray result = new JSONArray();
        List<String> componentIds = new ArrayList<>(Arrays.asList(panelForPageClient.getComponentIds().split(",")));
        for (String id : componentIds) {
            if (!StringUtils.isEmpty(id)) {
                PanelWidgetRelationClient panelWidgetRelationClient = panelWidgetRelationClientRepository.getOne(id);
                JSONObject jsonObject = JSON.parseObject(panelWidgetRelationClient.getDataString());
                Widget widget = widgetService.find(panelWidgetRelationClient.getWidgetId());
                WidgetView newWidget = widgetService.toView(widget);
                newWidget.setId(id);
                //拿取name值
                newWidget.setName(panelWidgetRelationClient.getWidgetName());
                result.add(mergeRelationData(widget, newWidget, jsonObject));
            }
        }
        return result;
    }

    /**
     * 目录（Widget / widget.json）+ 关系 data_string（实例属性）→ 下发给前端的元件对象。
     * emits / listens / events 是类型声明，只认目录，不许被 data_string 里的陈旧副本覆盖；
     * 草稿表和 client 表两条路必须走同一个合并，否则声明在发布后会变形（曾出现 listens 变成 [null]）。
     */
    private JSONObject mergeRelationData(Widget widget, WidgetView newWidget, JSONObject relationData) {
        JSONObject widgetObject = JSON.parseObject(JSON.toJSONString(newWidget));
        if (relationData != null && relationData.size() > 0) {
            for (String key : relationData.keySet()) {
                if ("emits".equals(key) || "listens".equals(key) || "events".equals(key)) {
                    continue;
                }
                widgetObject.put(key, relationData.get(key));
            }
        }
        widgetObject.put("emits", newWidget.getEmits());
        widgetObject.put("listens", newWidget.getListens());
        widgetObject.put("events", newWidget.getEvents());
        widgetObject.put("inputHandlerIds", com.cloume.maps.flexibleKanban.handler.WidgetPorts.ids(widget));
        return widgetObject;
    }

    private static final String LEAF_STYLES = "{\"border\":1,\"display\":\"flex\",\"height\":100,\"width\":100,\"overflow\":\"hidden\",\"padding_top\":0,\"padding_right\":0,\"padding_bottom\":0,\"padding_left\":0,\"flex_direction\":\"column\",\"justify_content\":\"flex-start\"}";

    @Override
    @Transactional
    public PanelForPage split(String panelId, String axis, String side) {
        PanelForPage panel = find(panelId);
        if (panel == null || Boolean.TRUE.equals(panel.getIsRemoved())) {
            throw new IllegalArgumentException("槽位不存在");
        }
        if (isVirtual(panel)) {
            throw new IllegalArgumentException("后台槽位不能切分");
        }
        List<PanelForPage> kids = visibleChildren(panel);
        if (!kids.isEmpty()) {
            throw new IllegalArgumentException("先点叶子槽位再切分");
        }
        String place = side == null ? "" : side.trim().toLowerCase();
        boolean row = "left".equals(place) || "right".equals(place)
                || axis == null || "row".equalsIgnoreCase(axis) || "horizontal".equalsIgnoreCase(axis);
        if ("top".equals(place) || "bottom".equals(place)) {
            row = false;
        }
        boolean emptyFirst = "left".equals(place) || "top".equals(place);
        JSONObject styles = parseStyles(panel.getStylesString());
        styles.put("display", "flex");
        styles.put("flex_direction", row ? "row" : "column");
        styles.put("width", 100);
        styles.put("height", 100);
        panel.setStylesString(styles.toJSONString());
        String ids = panel.getComponentIds();
        String keptName = panel.getName();
        panel.setComponentIds("");
        save(panel);

        PanelForPage first = createLeaf(panel, 0, row, 50);
        PanelForPage second = createLeaf(panel, 1, row, 50);
        PanelForPage kept = emptyFirst ? second : first;
        kept.setComponentIds(ids == null ? "" : ids);
        if (StringUtils.hasText(keptName)) {
            kept.setName(keptName);
        }
        save(first);
        save(second);
        moveWidgets(panel.getId(), kept.getId());
        return kept;
    }

    @Override
    @Transactional
    public PanelForPage merge(String panelId, String otherId) {
        PanelForPage panel = find(panelId);
        if (panel == null || Boolean.TRUE.equals(panel.getIsRemoved())) {
            throw new IllegalArgumentException("槽位不存在");
        }
        if (isVirtual(panel)) {
            throw new IllegalArgumentException("后台槽位不能合并");
        }
        List<PanelForPage> own = visibleChildren(panel);
        if (own.size() == 2 && visibleChildren(own.get(0)).isEmpty() && visibleChildren(own.get(1)).isEmpty()
                && !StringUtils.hasText(otherId)) {
            flattenChildren(panel, own.get(0), own.get(1));
            return panel;
        }
        if (!own.isEmpty()) {
            throw new IllegalArgumentException("只能合并一对叶子槽位");
        }
        PanelForPage parent = findParent(panel);
        if (parent == null) {
            throw new IllegalArgumentException("根槽位不能合并");
        }
        List<PanelForPage> siblings = visibleChildren(parent);
        PanelForPage other = pickSibling(siblings, panel, otherId);
        if (other == null) {
            throw new IllegalArgumentException("没有可合并的相邻槽位");
        }
        if (!visibleChildren(other).isEmpty()) {
            throw new IllegalArgumentException("相邻槽位还有下级，先合并那边");
        }
        if (siblings.size() == 2) {
            flattenChildren(parent, panel, other);
            return parent;
        }
        joinInto(panel, other);
        delete(other);
        return panel;
    }

    @Override
    @Transactional
    public PanelForPage insertAfter(String panelId, String side) {
        PanelForPage panel = find(panelId);
        if (panel == null || Boolean.TRUE.equals(panel.getIsRemoved())) {
            throw new IllegalArgumentException("槽位不存在");
        }
        if (isVirtual(panel)) {
            throw new IllegalArgumentException("后台槽位不能插入");
        }
        PanelForPage parent = findParent(panel);
        if (parent == null) {
            throw new IllegalArgumentException("根槽位不能在外侧插入");
        }
        List<PanelForPage> vis = visibleChildren(parent);
        int idx = -1;
        for (int i = 0; i < vis.size(); i++) {
            if (panel.getId().equals(vis.get(i).getId())) {
                idx = i;
                break;
            }
        }
        if (idx < 0) {
            throw new IllegalArgumentException("槽位不在这一栏里");
        }
        String place = side == null ? "" : side.trim().toLowerCase();
        boolean before = "before".equals(place) || "left".equals(place) || "top".equals(place);
        int insertAt = before ? idx : idx + 1;
        boolean row = isRow(parent);
        PanelForPage empty = createLeaf(parent, insertAt, row, 28);
        List<PanelForPage> next = new ArrayList<>(vis);
        next.add(insertAt, empty);
        shareWithNeighbors(next, insertAt, row);
        renumberChildren(parent, next);
        return empty;
    }

    @Override
    @Transactional
    public PanelForPage removeSlot(String panelId) {
        PanelForPage panel = find(panelId);
        if (panel == null || Boolean.TRUE.equals(panel.getIsRemoved())) {
            throw new IllegalArgumentException("槽位不存在");
        }
        if (isVirtual(panel)) {
            throw new IllegalArgumentException("后台槽位不能删除");
        }
        PanelForPage parent = findParent(panel);
        if (parent == null) {
            throw new IllegalArgumentException("根槽位不能删除");
        }
        boolean row = isRow(parent);
        String key = row ? "width" : "height";
        double gone = axisSize(panel, key);
        deleteSubtree(panel);
        List<PanelForPage> vis = visibleChildren(parent);
        if (vis.size() == 1) {
            liftChild(parent, vis.get(0));
            return parent;
        }
        if (!vis.isEmpty()) {
            giveShare(parent, vis, gone);
            renumberChildren(parent, vis);
        }
        return parent;
    }

    private void flattenChildren(PanelForPage parent, PanelForPage a, PanelForPage b) {
        String ids = joinIds(joinIds(parent.getComponentIds(), a.getComponentIds()), b.getComponentIds());
        moveWidgets(a.getId(), parent.getId());
        moveWidgets(b.getId(), parent.getId());
        parent.setComponentIds(ids);
        JSONObject styles = parseStyles(parent.getStylesString());
        styles.put("display", "flex");
        styles.put("flex_direction", "column");
        styles.put("width", 100);
        styles.put("height", 100);
        parent.setStylesString(styles.toJSONString());
        save(parent);
        delete(a);
        delete(b);
    }

    private PanelForPage createLeaf(PanelForPage parent, int order, boolean row, int share) {
        PanelForPage child = new PanelForPage();
        child.setPageId(parent.getPageId());
        child.setParentCode(parent.getCode());
        child.setName("槽位");
        child.setChildrenOrder(order);
        JSONObject styles = JSON.parseObject(LEAF_STYLES);
        int size = share <= 0 ? 50 : share;
        if (row) {
            styles.put("width", size);
            styles.put("height", 100);
        } else {
            styles.put("width", 100);
            styles.put("height", size);
        }
        child.setStylesString(styles.toJSONString());
        child = save(child);
        child.setCode(child.getId());
        return save(child);
    }

    private void shareWithNeighbors(List<PanelForPage> kids, int insertAt, boolean row) {
        if (kids == null || insertAt < 0 || insertAt >= kids.size()) {
            return;
        }
        String key = row ? "width" : "height";
        String other = row ? "height" : "width";
        PanelForPage empty = kids.get(insertAt);
        PanelForPage left = insertAt > 0 ? kids.get(insertAt - 1) : null;
        PanelForPage right = insertAt + 1 < kids.size() ? kids.get(insertAt + 1) : null;
        double leftSize = axisSize(left, key);
        double rightSize = axisSize(right, key);
        if (left != null && right != null) {
            setAxis(left, key, other, leftSize * 2.0 / 3.0);
            setAxis(right, key, other, rightSize * 2.0 / 3.0);
            setAxis(empty, key, other, (leftSize + rightSize) / 3.0);
            save(left);
            save(right);
            save(empty);
            return;
        }
        PanelForPage neighbor = left != null ? left : right;
        double size = axisSize(neighbor, key);
        if (neighbor == null || size <= 0) {
            return;
        }
        setAxis(neighbor, key, other, size * 2.0 / 3.0);
        setAxis(empty, key, other, size / 3.0);
        save(neighbor);
        save(empty);
    }

    private double axisSize(PanelForPage panel, String key) {
        if (panel == null || !StringUtils.hasText(key)) {
            return 0;
        }
        JSONObject styles = parseStyles(panel.getStylesString());
        Object raw = styles.get(key);
        if (raw instanceof Number) {
            return ((Number) raw).doubleValue();
        }
        if (raw == null) {
            return 50;
        }
        try {
            return Double.parseDouble(String.valueOf(raw));
        } catch (NumberFormatException e) {
            return 50;
        }
    }

    private void setAxis(PanelForPage panel, String key, String other, double value) {
        JSONObject styles = parseStyles(panel.getStylesString());
        styles.put(key, Math.max(8, (int) Math.round(value)));
        styles.put(other, 100);
        panel.setStylesString(styles.toJSONString());
    }

    private boolean isRow(PanelForPage panel) {
        JSONObject styles = parseStyles(panel == null ? null : panel.getStylesString());
        return "row".equalsIgnoreCase(styles.getString("flex_direction"));
    }

    private PanelForPage pickSibling(List<PanelForPage> siblings, PanelForPage panel, String otherId) {
        if (CollectionUtils.isEmpty(siblings) || panel == null) {
            return null;
        }
        int idx = -1;
        for (int i = 0; i < siblings.size(); i++) {
            if (panel.getId().equals(siblings.get(i).getId())) {
                idx = i;
                break;
            }
        }
        if (idx < 0) {
            return null;
        }
        if (StringUtils.hasText(otherId)) {
            PanelForPage other = null;
            int otherIdx = -1;
            for (int i = 0; i < siblings.size(); i++) {
                if (otherId.equals(siblings.get(i).getId())) {
                    other = siblings.get(i);
                    otherIdx = i;
                    break;
                }
            }
            if (other == null || Math.abs(otherIdx - idx) != 1) {
                return null;
            }
            return other;
        }
        if (siblings.size() != 2) {
            return null;
        }
        return siblings.get(idx == 0 ? 1 : 0);
    }

    private void joinInto(PanelForPage kept, PanelForPage other) {
        kept.setComponentIds(joinIds(kept.getComponentIds(), other.getComponentIds()));
        save(kept);
        moveWidgets(other.getId(), kept.getId());
    }

    private void renumberChildren(PanelForPage parent, List<PanelForPage> visibleInOrder) {
        int order = 0;
        for (PanelForPage child : visibleInOrder) {
            child.setChildrenOrder(order++);
            save(child);
        }
        List<PanelForPage> all = panelForPageRepository.findAllByParentCodeAndPageIdAndIsRemovedFalseOrderByChildrenOrderAsc(
                parent.getCode(), parent.getPageId());
        if (CollectionUtils.isEmpty(all)) {
            return;
        }
        for (PanelForPage child : all) {
            if (isVirtual(child)) {
                child.setChildrenOrder(order++);
                save(child);
            }
        }
    }

    private void moveWidgets(String fromPanelId, String toPanelId) {
        if (fromPanelId == null || toPanelId == null || fromPanelId.equals(toPanelId)) {
            return;
        }
        List<PanelWidgetRelation> list = panelWidgetRelationService.findAllByPanelId(fromPanelId);
        if (CollectionUtils.isEmpty(list)) {
            return;
        }
        for (PanelWidgetRelation rel : list) {
            if (rel == null || Boolean.TRUE.equals(rel.getIsRemoved())) {
                continue;
            }
            rel.setPanelId(toPanelId);
            panelWidgetRelationService.save(rel);
        }
    }

    private List<PanelForPage> visibleChildren(PanelForPage panel) {
        List<PanelForPage> all = panelForPageRepository.findAllByParentCodeAndPageIdAndIsRemovedFalseOrderByChildrenOrderAsc(
                panel.getCode(), panel.getPageId());
        List<PanelForPage> out = new ArrayList<>();
        if (CollectionUtils.isEmpty(all)) {
            return out;
        }
        for (PanelForPage child : all) {
            if (!isVirtual(child)) {
                out.add(child);
            }
        }
        return out;
    }

    private PanelForPage findParent(PanelForPage panel) {
        if (panel == null || !StringUtils.hasText(panel.getParentCode())) {
            return null;
        }
        List<PanelForPage> all = panelForPageRepository.findAllByPageIdAndIsRemovedFalse(panel.getPageId());
        for (PanelForPage item : all) {
            if (panel.getParentCode().equals(item.getCode())) {
                return item;
            }
        }
        return null;
    }

    private boolean isVirtual(PanelForPage panel) {
        if (panel == null) {
            return false;
        }
        JSONObject ext = panel.getExtensions();
        if (ext != null && Boolean.TRUE.equals(ext.getBoolean("isVirtual"))) {
            return true;
        }
        String name = panel.getName();
        return "后台".equals(name) || "虚拟panel".equals(name) || "页面级元件".equals(name);
    }

    private JSONObject parseStyles(String raw) {
        JSONObject styles = StringUtils.hasText(raw) ? JSON.parseObject(raw) : new JSONObject();
        return styles == null ? new JSONObject() : styles;
    }

    private String joinIds(String a, String b) {
        StringBuilder out = new StringBuilder();
        appendIds(out, a);
        appendIds(out, b);
        return out.toString();
    }

    private void appendIds(StringBuilder out, String raw) {
        if (!StringUtils.hasText(raw)) {
            return;
        }
        for (String id : raw.split(",")) {
            if (!StringUtils.hasText(id)) {
                continue;
            }
            if (out.length() > 0) {
                out.append(",");
            }
            out.append(id.trim());
        }
    }

    private void deleteSubtree(PanelForPage panel) {
        if (panel == null) {
            return;
        }
        List<PanelForPage> kids = panelForPageRepository.findAllByParentCodeAndPageIdAndIsRemovedFalseOrderByChildrenOrderAsc(
                panel.getCode(), panel.getPageId());
        if (!CollectionUtils.isEmpty(kids)) {
            for (PanelForPage kid : kids) {
                if (!isVirtual(kid)) {
                    deleteSubtree(kid);
                }
            }
        }
        dropWidgets(panel.getId());
        delete(panel);
    }

    private void dropWidgets(String panelId) {
        List<PanelWidgetRelation> list = panelWidgetRelationService.findAllByPanelId(panelId);
        if (CollectionUtils.isEmpty(list)) {
            return;
        }
        for (PanelWidgetRelation rel : list) {
            if (rel != null && !Boolean.TRUE.equals(rel.getIsRemoved())) {
                panelWidgetRelationService.delete(rel);
            }
        }
    }

    private void giveShare(PanelForPage parent, List<PanelForPage> remaining, double gone) {
        if (CollectionUtils.isEmpty(remaining)) {
            return;
        }
        boolean row = isRow(parent);
        String key = row ? "width" : "height";
        String other = row ? "height" : "width";
        double keep = 0;
        for (PanelForPage item : remaining) {
            keep += axisSize(item, key);
        }
        if (keep <= 0) {
            int each = Math.max(8, 100 / remaining.size());
            for (PanelForPage item : remaining) {
                setAxis(item, key, other, each);
                save(item);
            }
            return;
        }
        double scale = (keep + Math.max(0, gone)) / keep;
        for (PanelForPage item : remaining) {
            setAxis(item, key, other, axisSize(item, key) * scale);
            save(item);
        }
    }

    private void liftChild(PanelForPage parent, PanelForPage child) {
        List<PanelForPage> kids = visibleChildren(child);
        JSONObject styles = parseStyles(parent.getStylesString());
        JSONObject from = parseStyles(child.getStylesString());
        styles.put("display", "flex");
        String dir = from.getString("flex_direction");
        styles.put("flex_direction", StringUtils.hasText(dir) ? dir : "column");
        parent.setStylesString(styles.toJSONString());
        if (StringUtils.hasText(child.getName())) {
            parent.setName(child.getName());
        }
        if (kids.isEmpty()) {
            parent.setComponentIds(child.getComponentIds() == null ? "" : child.getComponentIds());
            save(parent);
            moveWidgets(child.getId(), parent.getId());
            delete(child);
            return;
        }
        save(parent);
        List<PanelForPage> all = panelForPageRepository.findAllByParentCodeAndPageIdAndIsRemovedFalseOrderByChildrenOrderAsc(
                child.getCode(), child.getPageId());
        if (!CollectionUtils.isEmpty(all)) {
            for (PanelForPage kid : all) {
                kid.setParentCode(parent.getCode());
                save(kid);
            }
        }
        delete(child);
        renumberChildren(parent, visibleChildren(parent));
    }

}
