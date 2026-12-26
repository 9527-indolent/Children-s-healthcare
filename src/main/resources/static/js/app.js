(function () {
    const { createApp, createRouter, createWebHashHistory } = { createRouter: VueRouter.createRouter, createWebHashHistory: VueRouter.createWebHashHistory, createApp: Vue.createApp };
    const C = window.PageComponents;

    const routes = [
        { path: '/', redirect: '/login' },
        { path: '/login', component: C.Login, meta: { public: true, title: '登录' } },
        { path: '/parent/home', component: C.ParentHome, meta: { roles: ['PARENT'], title: '首页' } },
        { path: '/parent/appointment', component: C.ParentAppointment, meta: { roles: ['PARENT'], title: '预约挂号' } },
        { path: '/parent/records', component: C.ParentRecords, meta: { roles: ['PARENT'], title: '就诊记录' } },
        { path: '/parent/growth', component: C.ParentGrowth, meta: { roles: ['PARENT'], title: '成长曲线' } },
        { path: '/parent/notices', component: C.ParentNotices, meta: { roles: ['PARENT'], title: '提醒' } },
        { path: '/nurse/workbench', component: C.NurseWorkbench, meta: { roles: ['NURSE'], title: '护士工作台' } },
        { path: '/doctor/workbench', component: C.DoctorWorkbench, meta: { roles: ['DOCTOR'], title: '医生工作台' } },
        { path: '/archives', component: C.Archives, meta: { roles: ['NURSE', 'DOCTOR'], title: '儿童档案' } },
        { path: '/growth', component: C.StaffGrowth, meta: { roles: ['NURSE', 'DOCTOR'], title: '生长发育' } },
        { path: '/doctor/consult/:visitId', component: C.Consult, meta: { roles: ['DOCTOR'], title: '接诊工作区' } },
        { path: '/admin/:tab?', component: C.Admin, meta: { roles: ['DEPT_ADMIN', 'SYS_ADMIN'], title: '管理中心' } },
        { path: '/:pathMatch(.*)*', redirect: '/login' }
    ];

    const router = createRouter({ history: createWebHashHistory(), routes });
    window.App.router = router;

    router.beforeEach((to, from, next) => {
        if (to.path === '/login') {
            if (App.store.token && App.store.user) {
                next(App.defaultPath(App.store.user.roleCode));
            } else {
                next();
            }
            return;
        }
        if (!App.store.token || !App.store.user) {
            next({ path: '/login', query: { redirect: to.fullPath } });
            return;
        }
        if (to.meta.roles && !to.meta.roles.includes(App.store.user.roleCode)) {
            next(App.defaultPath(App.store.user.roleCode));
            return;
        }
        next();
    });

    const navByRole = {
        NURSE: [
            { label: '工作台', to: '/nurse/workbench', icon: 'grid' },
            { label: '儿童档案', to: '/archives', icon: 'file' },
            { label: '生长发育', to: '/growth', icon: 'chart' }
        ],
        DOCTOR: [
            { label: '工作台', to: '/doctor/workbench', icon: 'grid' },
            { label: '儿童档案', to: '/archives', icon: 'file' },
            { label: '生长发育', to: '/growth', icon: 'chart' }
        ],
        DEPT_ADMIN: [
            { label: '管理首页', to: '/admin/dashboard', icon: 'grid' },
            { label: '药品规则', to: '/admin/rules', icon: 'pill' },
            { label: '排班与号源', to: '/admin/schedule', icon: 'calendar' },
            { label: '科室报表', to: '/admin/reports', icon: 'chart' },
            { label: '操作日志', to: '/admin/audit', icon: 'list' }
        ],
        SYS_ADMIN: [
            { label: '管理首页', to: '/admin/dashboard', icon: 'grid' },
            { label: '药品规则', to: '/admin/rules', icon: 'pill' },
            { label: '操作日志', to: '/admin/audit', icon: 'list' },
            { label: '用户与权限', to: '/admin/users', icon: 'users' },
            { label: '系统配置', to: '/admin/settings', icon: 'shield' }
        ]
    };

    const parentTabs = [
        { label: '首页', to: '/parent/home', icon: 'home' },
        { label: '预约', to: '/parent/appointment', icon: 'calendar' },
        { label: '记录', to: '/parent/records', icon: 'file' },
        { label: '成长', to: '/parent/growth', icon: 'chart' },
        { label: '提醒', to: '/parent/notices', icon: 'bell' }
    ];

    const app = createApp({
        data() {
            return { icons: App.iconPaths, parentTabs };
        },
        computed: {
            isLogin() { return this.$route.path === '/login'; },
            user() { return App.store.user || {}; },
            isParent() { return this.user.roleCode === 'PARENT'; },
            toasts() { return App.store.toasts; },
            navItems() { return navByRole[this.user.roleCode] || []; },
            pageTitle() { return this.$route.meta.title || '儿童智慧医护管理系统'; }
        },
        watch: {
            '$route.path'() { window.scrollTo(0, 0); }
        },
        methods: {
            async logout() {
                try { await App.api('/auth/logout', { method: 'POST' }); } catch (e) { /* ignore */ }
                App.clearAuth();
                App.toast('已退出登录');
                this.$router.replace('/login');
            }
        },
        template: `
        <div v-if="isLogin" class="login-root"><router-view></router-view></div>
        <div v-else-if="isParent" class="parent-stage">
            <div class="parent-phone">
                <header class="phone-top">
                    <div class="phone-brand"><span class="mini-logo">+</span><span>儿童智慧医护</span></div>
                    <div class="phone-user">{{ user.realName }}<em>{{ user.roleName }}</em><button class="phone-logout" @click="logout">退出</button></div>
                </header>
                <main class="phone-scroll"><router-view></router-view></main>
                <nav class="parent-tabs">
                    <router-link v-for="tab in parentTabs" :key="tab.to" :to="tab.to" class="parent-tab" :class="{ active: $route.path === tab.to }">
                        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path :d="icons[tab.icon]"/></svg>
                        <span>{{ tab.label }}</span>
                    </router-link>
                </nav>
            </div>
        </div>
        <div v-else class="desktop-shell">
            <aside class="sidebar">
                <div class="side-brand">
                    <div class="side-logo">+</div>
                    <div><strong>儿童智慧医护</strong><span>管理系统 · 演示版</span></div>
                </div>
                <div class="side-role">{{ user.roleName }}<em>{{ user.deptName || (user.deptId === 1 ? '儿科门诊' : '科室 ' + user.deptId) }}</em></div>
                <nav class="side-nav">
                    <router-link v-for="item in navItems" :key="item.to" :to="item.to" class="nav-item" :class="{ active: $route.path === item.to || $route.path.startsWith(item.to + '/') }">
                        <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7"><path :d="icons[item.icon]"/></svg>
                        <span>{{ item.label }}</span>
                    </router-link>
                </nav>
                <div class="side-foot">
                    <div class="side-motto">守护儿童 · 安全用药</div>
                    <small>课程演示版 · 软件工程 2402 第九组</small>
                </div>
            </aside>
            <div class="main-area">
                <header class="topbar">
                    <div class="topbar-left"><span class="topbar-kicker">儿童智慧医护管理系统</span><span class="topbar-sep">/</span><span class="topbar-title">{{ pageTitle }}</span></div>
                    <div class="topbar-right">
                        <span class="role-pill">{{ user.roleName }}</span>
                        <span class="topbar-user">{{ user.realName }}</span>
                        <button class="btn text small" @click="logout">退出</button>
                    </div>
                </header>
                <main class="page"><router-view></router-view></main>
            </div>
        </div>
        <div class="toast-stack">
            <div v-for="t in toasts" :key="t.id" class="toast" :class="t.type">{{ t.message }}</div>
        </div>
        `
    });
    app.use(router);
    app.mount('#app');
})();
