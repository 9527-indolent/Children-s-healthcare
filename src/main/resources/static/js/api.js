(function () {
    const { reactive } = Vue;
    const store = reactive({
        token: localStorage.getItem('cc_token') || '',
        user: JSON.parse(localStorage.getItem('cc_user') || 'null'),
        toasts: []
    });

    function setAuth(token, user) {
        store.token = token;
        store.user = user;
        localStorage.setItem('cc_token', token);
        localStorage.setItem('cc_user', JSON.stringify(user));
    }

    function clearAuth() {
        store.token = '';
        store.user = null;
        localStorage.removeItem('cc_token');
        localStorage.removeItem('cc_user');
    }

    function toast(message, type) {
        const item = { id: Date.now() + Math.random(), message, type: type || 'info' };
        store.toasts.push(item);
        setTimeout(() => {
            const index = store.toasts.findIndex(t => t.id === item.id);
            if (index >= 0) store.toasts.splice(index, 1);
        }, 3200);
    }

    async function api(path, options) {
        const opts = Object.assign({}, options || {});
        const headers = Object.assign({}, opts.headers || {});
        if (store.token) headers.Authorization = 'Bearer ' + store.token;
        if (opts.body && typeof opts.body !== 'string') {
            headers['Content-Type'] = 'application/json;charset=UTF-8';
            opts.body = JSON.stringify(opts.body);
        }
        opts.headers = headers;
        let res;
        try {
            res = await fetch('/api' + path, opts);
        } catch (e) {
            throw new Error('无法连接服务，请确认后端已经启动');
        }
        let payload = null;
        try {
            payload = await res.json();
        } catch (e) {
            payload = null;
        }
        if (res.status === 401 && !path.startsWith('/auth/login')) {
            clearAuth();
            toast('登录已过期，请重新登录', 'error');
            window.location.hash = '#/login';
            throw new Error('登录已过期');
        }
        if (!res.ok || (payload && payload.code !== 0)) {
            const message = (payload && payload.message) || ('请求失败（HTTP ' + res.status + '）');
            throw new Error(message);
        }
        return payload ? payload.data : null;
    }

    function defaultPath(role) {
        switch (role) {
            case 'PARENT': return '/parent/home';
            case 'NURSE': return '/nurse/workbench';
            case 'DOCTOR': return '/doctor/workbench';
            case 'DEPT_ADMIN':
            case 'SYS_ADMIN': return '/admin/dashboard';
            default: return '/login';
        }
    }

    function todayStr() {
        const d = new Date();
        const pad = n => String(n).padStart(2, '0');
        return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate());
    }

    function parseDate(s) {
        if (!s) return null;
        return new Date(String(s).replace(' ', 'T') + (String(s).length <= 10 ? 'T00:00:00' : ''));
    }

    function shortDate(s) {
        if (!s) return '';
        const str = String(s).slice(0, 10);
        return str.slice(5, 7) + '/' + str.slice(8, 10);
    }

    function weekLabel(s) {
        const d = parseDate(s);
        if (!d || isNaN(d.getTime())) return '';
        return ['周日', '周一', '周二', '周三', '周四', '周五', '周六'][d.getDay()];
    }

    function prettyDate(s) {
        if (!s) return '';
        const str = String(s).slice(0, 10);
        return Number(str.slice(5, 7)) + '月' + Number(str.slice(8, 10)) + '日';
    }

    const roleNames = {
        PARENT: '家长',
        NURSE: '护士',
        DOCTOR: '儿科医生',
        DEPT_ADMIN: '科室管理员',
        SYS_ADMIN: '系统管理员'
    };

    const eventNames = {
        LOGIN: '登录',
        LOGOUT: '退出',
        SYSTEM_INIT: '系统初始化',
        ARCHIVE_CREATE: '新建档案',
        ARCHIVE_STATUS: '档案状态',
        ARCHIVE_SUPPLEMENT: '档案补充',
        GROWTH_RECORD: '生长测量',
        GROWTH_WITHDRAW: '撤回生长测量',
        PRESCRIPTION_CHECK: '处方校验',
        PRESCRIPTION_SUBMIT: '提交处方',
        APPOINTMENT_BOOK: '预约挂号',
        APPOINTMENT_CANCEL: '取消预约',
        SIGNIN: '签到分诊',
        CONSULT_START: '开始接诊',
        VISIT_UPDATE: '保存诊断',
        VISIT_COMPLETE: '完成接诊',
        QUEUE_CALL: '候诊叫号',
        QUEUE_SKIP: '候诊过号',
        QUEUE_REQUEUE: '重新候诊',
        SCHEDULE_UPDATE: '排班调整',
        PARENT_BIND: '绑定儿童',
        RULE_UPDATE: '规则修改',
        RULE_CREATE: '新增规则',
        RULE_DELETE: '删除规则',
        RULE_REVIEW: '规则审核',
        REGISTER: '注册账号',
        USER_DEACTIVATE: '注销账号',
        USER_CREATE: '新增账号',
        USER_UPDATE: '账号修改',
        USER_RESET_PASSWORD: '重置口令',
        USER_UNLOCK: '解除锁定',
        USER_ACTIVATE: '启用账号',
        DICT_UPDATE: '字典修改',
        PARAM_UPDATE: '参数修改',
        REPORT_EXPORT: '报表导出'
    };

    const iconPaths = {
        home: 'M3 10.5 12 3l9 7.5M5 9.5V21h14V9.5M9 21v-6h6v6',
        calendar: 'M4 6h16v15H4zM4 10h16M8 3v5M16 3v5M8 14h3M8 18h3M13 14h3M13 18h3',
        file: 'M6 3h8l4 4v14H6zM14 3v5h4M9 13h6M9 17h6',
        chart: 'M4 20V10M10 20V4M16 20v-7M22 20H2',
        users: 'M16 21v-2a4 4 0 0 0-4-4H6a4 4 0 0 0-4 4v2M9 11a4 4 0 1 0 0-8 4 4 0 0 0 0 8M22 21v-2a4 4 0 0 0-3-3.87M16 3.13a4 4 0 0 1 0 7.75',
        shield: 'M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6zM9 12l2 2 4-4',
        pill: 'M10.5 20.5a7.07 7.07 0 0 1-10-10l10-10a7.07 7.07 0 0 1 10 10zM8.5 8.5l7 7',
        grid: 'M3 3h7v7H3zM14 3h7v7h-7zM14 14h7v7h-7zM3 14h7v7H3z',
        list: 'M8 6h13M8 12h13M8 18h13M3 6h.01M3 12h.01M3 18h.01',
        logout: 'M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4M16 17l5-5-5-5M21 12H9',
        heart: 'M20.8 4.6a5.5 5.5 0 0 0-7.8 0L12 5.7l-1-1.1a5.5 5.5 0 0 0-7.8 7.8l1 1.1L12 21l7.8-7.5 1-1.1a5.5 5.5 0 0 0 0-7.8z',
        search: 'M11 19a8 8 0 1 0 0-16 8 8 0 0 0 0 16zM21 21l-4.35-4.35',
        arrow: 'M5 12h14M13 6l6 6-6 6',
        check: 'M5 12l5 5L20 7',
        alert: 'M12 9v4M12 17h.01M10.3 3.9 1.8 18a2 2 0 0 0 1.7 3h17a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0z'
        , bell: 'M18 8a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9M10 21h4'
    };

    window.App = {
        store, setAuth, clearAuth, toast, api, defaultPath, todayStr, parseDate, shortDate,
        weekLabel, prettyDate, roleNames, eventNames, iconPaths
    };
})();
