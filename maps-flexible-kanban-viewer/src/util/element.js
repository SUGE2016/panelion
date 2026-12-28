import "element-plus/theme-chalk/base.css";
import Vue from "vue";
import {
  Badge, Button, Dialog, Drawer, Dropdown, DropdownItem, DropdownMenu,
  Form, FormItem, Input, Loading, MessageBox, Switch, TabPane, Tabs, Tooltip,
} from "element-ui";

[Badge, Button, Dialog, Drawer, Dropdown, DropdownItem, DropdownMenu,
  Form, FormItem, Input, Switch, TabPane, Tabs, Tooltip].forEach(component => Vue.use(component));
Vue.use(Loading.directive);
Vue.prototype.$msgbox = MessageBox;
Vue.prototype.$confirm = MessageBox.confirm;
