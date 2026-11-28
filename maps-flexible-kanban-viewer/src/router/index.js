import Vue from "vue";
import VueRouter from "vue-router";

Vue.use(VueRouter);

const originalPush = VueRouter.prototype.push;
const originalReplace = VueRouter.prototype.replace;
VueRouter.prototype.push = function push(location) {
  return originalPush.call(this, location).catch((err) => err);
};
VueRouter.prototype.replace = function replace(location) {
  return originalReplace.call(this, location).catch((err) => err);
};

const EmbedFrame = () => import("../views/frame/EmbedFrame.vue");

const routes = [
  {
    path: "/",
    redirect: "/login",
  },
  {
    path: "/login",
    name: "登录",
    meta: { title: "登录" },
    component: () => import("../login.vue"),
  },
];

export const asyncRouterMap = [
  {
    path: "/index",
    name: "index",
    component: () => import("../index.vue"),
    redirect: "/apps",
    children: [
      {
        path: "/apps",
        name: "apps",
        component: () => import("../views/apps/Apps.vue"),
        meta: {
          title: "应用",
          roles: [
            {
              key: "Flex_AppList",
              value: "read",
            },
          ],
        },
      },
      {
        path: "/settings",
        name: "settings",
        component: () => import("../views/other/Settings.vue"),
        meta: { title: "设置" },
      },
      {
        path: "/editor",
        name: "appEditor",
        component: EmbedFrame,
        meta: { title: "编辑", frame: "creator", hash: "/apps" },
      },
      {
        path: "/themes",
        name: "theme",
        component: EmbedFrame,
        meta: { title: "主题", frame: "creator", hash: "/themes" },
      },
      {
        path: "/manage",
        name: "manage",
        component: EmbedFrame,
        meta: { title: "管理", frame: "manager", hash: "/widgets" },
      },
      {
        path: "/frame/:id",
        name: "shellEmbed",
        component: EmbedFrame,
        meta: { title: "嵌入", frame: "embed" },
      },
      {
        path: "/app/:pageId?",
        name: "app",
        component: () => import("../views/app/App.vue"),
        meta: {
          title: "看板",
          roles: [
            {
              key: "Flex_AppList",
              value: "read",
            },
          ],
        },
      },
    ],
  },
];

const router = new VueRouter({
  mode: "hash",
  base: process.env.BASE_URL,
  routes,
});

export default router;

router.$addRoutes = (params) => {
  router.matcher = new VueRouter({
    routes,
  }).matcher;
  router.matcher.addRoutes(params);
};
