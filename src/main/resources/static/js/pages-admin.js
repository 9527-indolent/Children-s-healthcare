(function () {
    window.PageComponents = window.PageComponents || {};
    const C = window.PageComponents;

    C.Admin = {
        data() {
            return {
                tab: 'dashboard', loading: true, error: '',
                dashboard: null, rules: [], logs: [], users: [], permissions: [],
                schedules: [], doctors: [], scheduleFrom: '', scheduleTo: '', scheduleError: '',
                scheduleForm: { doctorId: '', date: '', period: '08:30-09:00', total: 4 }, scheduleSaving: false,
                periods: ['08:30-09:00', '09:00-09:30', '09:30-10:00', '10:00-10:30'],
                reportFrom: '', reportTo: '', reportRows: [], reportTotals: {},
                departments: [], showUser: false, userEdit: null, userSaving: false,
                dicts: [], params: [], dictForm: { dictType: 'report_type', dictCode: '', dictLabel: '', sortNo: 0 },
                paramForm: { paramKey: '', paramName: '', paramValue: '', description: '' },
                filterType: '', filterKeyword: '', ruleKeyword: '', drugs: [],
                showEdit: false, edit: null, saving: false, deactivatingId: null,
                eventTypes: [
                    { value: '', label: '全部事件' },
                    { value: 'LOGIN', label: '登录' },
                    { value: 'ARCHIVE_CREATE', label: '新建档案' },
                    { value: 'ARCHIVE_SUPPLEMENT', label: '档案补充' },
                    { value: 'PRESCRIPTION_CHECK', label: '处方校验' },
                    { value: 'PRESCRIPTION_SUBMIT', label: '提交处方' },
                    { value: 'APPOINTMENT_BOOK', label: '预约挂号' },
                    { value: 'SIGNIN', label: '签到分诊' },
                    { value: 'GROWTH_WITHDRAW', label: '撤回生长测量' },
                    { value: 'QUEUE_CALL', label: '候诊叫号' },
                    { value: 'QUEUE_SKIP', label: '候诊过号' },
                    { value: 'QUEUE_REQUEUE', label: '重新候诊' },
                    { value: 'SCHEDULE_UPDATE', label: '排班调整' },
                    { value: 'RULE_UPDATE', label: '规则修改' },
                    { value: 'RULE_CREATE', label: '新增规则' },
                    { value: 'RULE_DELETE', label: '删除规则' },
                    { value: 'RULE_REVIEW', label: '规则审核' },
                    { value: 'PARENT_BIND', label: '绑定儿童' },
                    { value: 'REGISTER', label: '注册账号' },
                    { value: 'USER_DEACTIVATE', label: '注销账号' },
                    { value: 'USER_CREATE', label: '新增账号' },
                    { value: 'USER_UPDATE', label: '账号修改' },
                    { value: 'USER_RESET_PASSWORD', label: '重置口令' },
                    { value: 'USER_UNLOCK', label: '解除锁定' },
                    { value: 'USER_ACTIVATE', label: '启用账号' },
                    { value: 'DICT_UPDATE', label: '字典修改' },
                    { value: 'PARAM_UPDATE', label: '参数修改' },
                    { value: 'REPORT_EXPORT', label: '报表导出' }
                ]
            };
        },
        computed: {
            tabTitle() {
                return { dashboard: '管理首页', rules: '药品剂量规则', schedule: '排班与号源', reports: '科室报表', audit: '操作日志', users: '用户与权限', settings: '系统配置' }[this.tab] || '管理首页';
            },
            tabSubtitle() {
                return {
                    dashboard: '科室运行概览与最近操作审计',
                    rules: '维护儿童用药安全校验规则',
                    schedule: '维护本科室医生排班与每日号源',
                    reports: '本科室预约、就诊、处方与用药拦截统计',
                    audit: '全链路操作留痕，可按事件与关键字检索',
                    users: '账号、角色权限与数据范围',
                    settings: '系统字典与运行参数统一维护'
                }[this.tab] || '';
            },
            isSysAdmin() {
                return !!(App.store.user && App.store.user.roleCode === 'SYS_ADMIN');
            },
            isDeptAdmin() {
                return !!(App.store.user && App.store.user.roleCode === 'DEPT_ADMIN');
            },
            roleGroups() {
                const order = ['PARENT', 'NURSE', 'DOCTOR', 'DEPT_ADMIN', 'SYS_ADMIN'];
                const map = {};
                this.permissions.forEach(p => {
                    if (!map[p.roleCode]) map[p.roleCode] = { roleCode: p.roleCode, roleName: p.roleName, dataScope: p.dataScope, permissions: [] };
                    map[p.roleCode].permissions.push(p);
                });
                return order.filter(r => map[r]).map(r => map[r]);
            }
        },
        watch: {
            '$route.params.tab'() { this.tab = this.$route.params.tab || 'dashboard'; this.loadTab(); }
        },
        mounted() {
            this.tab = this.$route.params.tab || 'dashboard';
            this.loadTab();
        },
        methods: {
            async loadTab() {
                this.loading = true; this.error = '';
                try {
                    if (this.tab === 'dashboard') {
                        this.dashboard = await App.api('/admin/dashboard');
                    } else if (this.tab === 'rules') {
                        let url = '/admin/rules';
                        if (this.ruleKeyword) url += '?keyword=' + encodeURIComponent(this.ruleKeyword);
                        const jobs = [App.api(url)];
                        if (this.isSysAdmin) jobs.push(App.api('/admin/drugs'));
                        const result = await Promise.all(jobs);
                        this.rules = result[0];
                        if (result[1]) this.drugs = result[1];
                    } else if (this.tab === 'schedule') {
                        await this.loadSchedule();
                    } else if (this.tab === 'reports') {
                        if (!this.reportFrom) {
                            const d = new Date(); d.setDate(d.getDate() - 6);
                            this.reportFrom = this.dateStr(d);
                        }
                        if (!this.reportTo) this.reportTo = App.todayStr();
                        const data = await App.api('/admin/reports?from=' + encodeURIComponent(this.reportFrom)
                            + '&to=' + encodeURIComponent(this.reportTo));
                        this.reportRows = data.rows || [];
                        this.reportTotals = data.totals || {};
                    } else if (this.tab === 'audit') {
                        await this.loadAudit();
                    } else if (this.tab === 'users') {
                        const result = await Promise.all([App.api('/admin/users'), App.api('/admin/role-permissions'),
                            App.api('/admin/departments')]);
                        this.users = result[0]; this.permissions = result[1]; this.departments = result[2];
                    } else if (this.tab === 'settings') {
                        const result = await Promise.all([App.api('/admin/dicts'), App.api('/admin/params')]);
                        this.dicts = result[0]; this.params = result[1];
                    }
                } catch (e) { this.error = e.message; }
                finally { this.loading = false; }
            },
            scheduleDefaults() {
                const from = new Date();
                const to = new Date(); to.setDate(to.getDate() + 6);
                const pad = n => String(n).padStart(2, '0');
                return {
                    from: from.getFullYear() + '-' + pad(from.getMonth() + 1) + '-' + pad(from.getDate()),
                    to: to.getFullYear() + '-' + pad(to.getMonth() + 1) + '-' + pad(to.getDate())
                };
            },
            async loadSchedule() {
                this.scheduleError = '';
                const defaults = this.scheduleDefaults();
                if (!this.scheduleFrom) this.scheduleFrom = defaults.from;
                if (!this.scheduleTo) this.scheduleTo = defaults.to;
                if (!this.scheduleFrom || !this.scheduleTo) {
                    this.scheduleError = '请选择查询开始日期和结束日期';
                    return;
                }
                if (this.scheduleFrom > this.scheduleTo) {
                    this.scheduleError = '结束日期不能早于开始日期，请调整查询范围，或点击“恢复默认日期”。';
                    return;
                }
                const span = Math.round((new Date(this.scheduleTo + 'T00:00:00') - new Date(this.scheduleFrom + 'T00:00:00')) / 86400000);
                if (span > 31) {
                    this.scheduleError = '一次最多查询 31 天的排班';
                    return;
                }
                try {
                    const result = await Promise.all([
                        App.api('/admin/schedules?from=' + encodeURIComponent(this.scheduleFrom) + '&to=' + encodeURIComponent(this.scheduleTo)),
                        App.api('/admin/doctors')
                    ]);
                    this.schedules = result[0].map(s => Object.assign({}, s, { editTotal: s.total }));
                    this.doctors = result[1];
                    if (!this.scheduleForm.doctorId && this.doctors.length) this.scheduleForm.doctorId = this.doctors[0].id;
                    if (!this.scheduleForm.date) this.scheduleForm.date = App.todayStr();
                } catch (e) {
                    this.scheduleError = e.message;
                }
            },
            resetScheduleRange() {
                const defaults = this.scheduleDefaults();
                this.scheduleFrom = defaults.from;
                this.scheduleTo = defaults.to;
                this.scheduleError = '';
                this.loadTab();
            },
            async loadAudit() {
                let url = '/admin/audit-logs?limit=100';
                if (this.filterType) url += '&type=' + encodeURIComponent(this.filterType);
                if (this.filterKeyword) url += '&keyword=' + encodeURIComponent(this.filterKeyword);
                this.logs = await App.api(url);
            },
            async searchAudit() {
                this.loading = true;
                try { await this.loadAudit(); }
                catch (e) { App.toast(e.message, 'error'); }
                finally { this.loading = false; }
            },
            searchRules() { this.loadTab(); },
            async saveSlotTotal(s) {
                const total = Number(s.editTotal);
                if (!Number.isFinite(total) || total < 0 || total > 99) {
                    App.toast('号源总数应为 0 至 99', 'error'); return;
                }
                try {
                    if (s.slotId) {
                        await App.api('/admin/slots/' + s.slotId, { method: 'PUT', body: { total } });
                    } else {
                        await App.api('/admin/schedules', { method: 'POST',
                            body: { doctorId: s.doctorId, date: s.workDate, period: s.period, total } });
                    }
                    App.toast('号源已更新');
                    await this.loadTab();
                } catch (e) { App.toast(e.message, 'error'); }
            },
            async addSchedule() {
                const f = this.scheduleForm;
                if (!f.doctorId || !f.date || !f.period) { App.toast('请填写医生、日期和时段', 'error'); return; }
                const total = Number(f.total);
                if (!Number.isFinite(total) || total < 0 || total > 99) { App.toast('号源总数应为 0 至 99', 'error'); return; }
                this.scheduleSaving = true;
                try {
                    await App.api('/admin/schedules', { method: 'POST',
                        body: { doctorId: Number(f.doctorId), date: f.date, period: f.period, total } });
                    App.toast('排班已保存');
                    await this.loadTab();
                } catch (e) { App.toast(e.message, 'error'); }
                finally { this.scheduleSaving = false; }
            },
            dateStr(d) {
                const pad = n => String(n).padStart(2, '0');
                return d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate());
            },
            async exportReport() {
                try {
                    const res = await fetch('/api/admin/reports/export?from=' + encodeURIComponent(this.reportFrom)
                        + '&to=' + encodeURIComponent(this.reportTo), {
                        headers: { Authorization: 'Bearer ' + App.store.token }
                    });
                    if (!res.ok) {
                        const text = await res.text();
                        throw new Error(text || '导出失败');
                    }
                    const blob = await res.blob();
                    const url = URL.createObjectURL(blob);
                    const a = document.createElement('a');
                    a.href = url;
                    a.download = '科室报表_' + this.reportFrom + '_' + this.reportTo + '.csv';
                    document.body.appendChild(a);
                    a.click();
                    a.remove();
                    URL.revokeObjectURL(url);
                } catch (e) { App.toast(e.message || '导出失败', 'error'); }
            },
            eventLabel(type) { return App.eventNames[type] || type; },
            roleName(code) { return App.roleNames[code] || code; },
            canDeactivate(user) {
                return this.isSysAdmin && user.status === 1
                    && App.store.user && user.id !== App.store.user.id;
            },
            resultClass(result) {
                if (['SUCCESS', 'PASS'].includes(result)) return 'ok';
                if (result === 'WARN') return 'warn';
                if (['FAIL', 'BLOCK'].includes(result)) return 'bad';
                return 'neutral';
            },
            formatNum(v) {
                if (v === null || v === undefined || v === '') return '—';
                const n = Number(v);
                return isNaN(n) ? v : n;
            },
            openEdit(rule) {
                this.edit = Object.assign({ isNew: false }, rule);
                this.showEdit = true;
            },
            async openCreateRule() {
                if (!this.isSysAdmin) return;
                try {
                    if (!this.drugs.length) this.drugs = await App.api('/admin/drugs');
                } catch (e) { App.toast(e.message, 'error'); return; }
                this.edit = {
                    isNew: true, id: null, drugCode: '', drugName: '', ruleNo: '', ageMin: 0, ageMax: 144,
                    route: '', doseBasis: 'weight', doseMax: '', doseMin: '', version: 'V2026.1',
                    note: '', unit: ''
                };
                this.showEdit = true;
            },
            onDrugChange() {
                if (!this.edit) return;
                const drug = this.drugs.find(d => d.drugCode === this.edit.drugCode);
                if (drug) {
                    this.edit.drugName = drug.drugName;
                    this.edit.route = drug.route;
                    this.edit.unit = drug.unit;
                }
            },
            async saveRule() {
                if (!this.edit) return;
                const isNew = !!this.edit.isNew;
                const ageMin = this.edit.ageMin === '' || this.edit.ageMin === null || this.edit.ageMin === undefined ? NaN : Number(this.edit.ageMin);
                const ageMax = this.edit.ageMax === '' || this.edit.ageMax === null || this.edit.ageMax === undefined ? NaN : Number(this.edit.ageMax);
                if (!Number.isFinite(ageMin) || !Number.isFinite(ageMax) || ageMin < 0 || ageMax > 240 || ageMin > ageMax) {
                    App.toast('请填写正确的适用月龄范围（0–240 月）', 'error'); return;
                }
                const doseMax = this.edit.doseMax === '' || this.edit.doseMax === null || this.edit.doseMax === undefined ? NaN : Number(this.edit.doseMax);
                if (!Number.isFinite(doseMax) || doseMax <= 0) { App.toast('每日上限必须大于 0', 'error'); return; }
                const doseMin = (this.edit.doseMin === '' || this.edit.doseMin === null || this.edit.doseMin === undefined) ? null : Number(this.edit.doseMin);
                if (doseMin !== null && (!Number.isFinite(doseMin) || doseMin < 0 || doseMin > doseMax)) {
                    App.toast('每日下限不能小于 0 或大于上限', 'error'); return;
                }
                if (!this.edit.version || !String(this.edit.version).trim()) { App.toast('请填写规则版本', 'error'); return; }
                if (isNew) {
                    if (!this.edit.drugCode) { App.toast('请选择药品', 'error'); return; }
                    if (!this.edit.ruleNo || !String(this.edit.ruleNo).trim()) { App.toast('请填写规则编号', 'error'); return; }
                    if (!this.edit.route) { App.toast('请选择药品后再保存', 'error'); return; }
                    if (!this.edit.doseBasis) { App.toast('请选择剂量基准', 'error'); return; }
                }
                this.saving = true;
                try {
                    const body = {
                        ageMin: ageMin, ageMax: ageMax, doseMax: doseMax, doseMin: doseMin,
                        version: String(this.edit.version).trim(), note: this.edit.note || ''
                    };
                    if (isNew) {
                        body.drugCode = this.edit.drugCode;
                        body.ruleNo = String(this.edit.ruleNo).trim();
                        body.route = this.edit.route;
                        body.doseBasis = this.edit.doseBasis;
                        await App.api('/admin/rules', { method: 'POST', body });
                        App.toast('规则已新增');
                        this.ruleKeyword = '';
                    } else {
                        await App.api('/admin/rules/' + this.edit.id, { method: 'PUT', body });
                        App.toast('规则已更新');
                    }
                    this.showEdit = false;
                    await this.loadTab();
                } catch (e) { App.toast(e.message, 'error'); }
                finally { this.saving = false; }
            },
            async deleteRule(rule) {
                if (!this.isSysAdmin || !rule) return;
                if (!window.confirm('确认删除规则“' + rule.ruleNo + '”（' + rule.drugName + '，'
                        + rule.ageMin + '–' + rule.ageMax + ' 月）吗？删除后该年龄段将不再参与用药校验。')) return;
                try {
                    await App.api('/admin/rules/' + rule.id, { method: 'DELETE' });
                    App.toast('规则已删除');
                    await this.loadTab();
                } catch (e) { App.toast(e.message, 'error'); }
            },
            async reviewRule(rule, approved) {
                if (!this.isDeptAdmin || !rule) return;
                const note = window.prompt(approved ? '审核说明（可选）' : '退回原因', '');
                if (note === null) return;
                if (!approved && !note.trim()) { App.toast('退回时请填写原因', 'error'); return; }
                try {
                    const result = await App.api('/admin/rules/' + rule.id + '/review', {
                        method: 'POST', body: { approved, note }
                    });
                    App.toast(result.message);
                    await this.loadTab();
                } catch (e) { App.toast(e.message, 'error'); }
            },
            async deactivate(user) {
                if (!this.canDeactivate(user)) return;
                if (!window.confirm('确认注销账号“' + user.username + '”（' + user.realName
                        + '）吗？注销后该账号将无法登录，但历史记录会保留。')) return;
                this.deactivatingId = user.id;
                try {
                    await App.api('/admin/users/' + user.id + '/deactivate', { method: 'POST' });
                    App.toast('账号已注销');
                    await this.loadTab();
                } catch (e) { App.toast(e.message, 'error'); }
                finally { this.deactivatingId = null; }
            },
            isCurrentUser(user) {
                return !!(App.store.user && user && user.id === App.store.user.id);
            },
            openCreateUser() {
                this.userEdit = {
                    isNew: true, id: null, username: '', realName: '', roleCode: 'NURSE',
                    deptId: this.departments.length ? this.departments[0].id : 1, password: ''
                };
                this.showUser = true;
            },
            openEditUser(user) {
                this.userEdit = {
                    isNew: false, id: user.id, username: user.username, realName: user.realName,
                    roleCode: user.roleCode, deptId: user.deptId, password: ''
                };
                this.showUser = true;
            },
            async saveUser() {
                const f = this.userEdit;
                if (!f) return;
                if (!f.realName || !String(f.realName).trim()) { App.toast('请填写姓名', 'error'); return; }
                if (f.isNew) {
                    if (!f.username || !String(f.username).trim()) { App.toast('请填写账号', 'error'); return; }
                    if (!f.password || f.password.length < 6) { App.toast('密码至少 6 位', 'error'); return; }
                }
                this.userSaving = true;
                try {
                    if (f.isNew) {
                        await App.api('/admin/users', { method: 'POST', body: {
                            username: String(f.username).trim(), realName: String(f.realName).trim(),
                            roleCode: f.roleCode, deptId: Number(f.deptId), password: f.password
                        } });
                        App.toast('账号已创建');
                    } else {
                        await App.api('/admin/users/' + f.id, { method: 'PUT', body: {
                            realName: String(f.realName).trim(), roleCode: f.roleCode, deptId: Number(f.deptId)
                        } });
                        App.toast('账号已更新');
                    }
                    this.showUser = false;
                    await this.loadTab();
                } catch (e) { App.toast(e.message, 'error'); }
                finally { this.userSaving = false; }
            },
            async resetPassword(user) {
                if (this.isCurrentUser(user)) { App.toast('请勿在当前登录会话中重置自己的口令', 'error'); return; }
                const password = window.prompt('请输入新密码（6–32 位）');
                if (password === null) return;
                if (!password || password.length < 6 || password.length > 32) { App.toast('密码长度需为 6–32 位', 'error'); return; }
                try {
                    await App.api('/admin/users/' + user.id + '/reset-password', { method: 'POST', body: { password } });
                    App.toast('口令已重置，原会话已失效');
                } catch (e) { App.toast(e.message, 'error'); }
            },
            async unlockUser(user) {
                try {
                    await App.api('/admin/users/' + user.id + '/unlock', { method: 'POST' });
                    App.toast('账号已解锁');
                    await this.loadTab();
                } catch (e) { App.toast(e.message, 'error'); }
            },
            async activateUser(user) {
                if (!window.confirm('确认启用账号“' + user.username + '”吗？')) return;
                try {
                    await App.api('/admin/users/' + user.id + '/activate', { method: 'POST' });
                    App.toast('账号已启用');
                    await this.loadTab();
                } catch (e) { App.toast(e.message, 'error'); }
            },
            async saveDict(d) {
                try {
                    await App.api('/admin/dicts/' + d.id, { method: 'PUT', body: {
                        dictLabel: d.dictLabel, sortNo: Number(d.sortNo), status: Number(d.status)
                    } });
                    App.toast('字典已更新');
                    await this.loadTab();
                } catch (e) { App.toast(e.message, 'error'); }
            },
            async addDict() {
                const f = this.dictForm;
                if (!f.dictType || !f.dictCode || !f.dictLabel) { App.toast('请填写字典类型、编码和名称', 'error'); return; }
                try {
                    await App.api('/admin/dicts', { method: 'POST', body: {
                        dictType: f.dictType, dictCode: f.dictCode, dictLabel: f.dictLabel,
                        sortNo: Number(f.sortNo), status: 1
                    } });
                    App.toast('字典已新增');
                    this.dictForm = { dictType: f.dictType, dictCode: '', dictLabel: '', sortNo: 0 };
                    await this.loadTab();
                } catch (e) { App.toast(e.message, 'error'); }
            },
            async deleteDict(d) {
                if (!window.confirm('确认删除字典“' + d.dictLabel + '”吗？')) return;
                try {
                    await App.api('/admin/dicts/' + d.id, { method: 'DELETE' });
                    App.toast('字典已删除');
                    await this.loadTab();
                } catch (e) { App.toast(e.message, 'error'); }
            },
            async saveParam(p) {
                try {
                    await App.api('/admin/params', { method: 'POST', body: {
                        paramKey: p.paramKey, paramName: p.paramName, paramValue: p.paramValue,
                        description: p.description
                    } });
                    App.toast('参数已保存');
                    await this.loadTab();
                } catch (e) { App.toast(e.message, 'error'); }
            },
            async addParam() {
                const f = this.paramForm;
                if (!f.paramKey || !f.paramName || f.paramValue === '') { App.toast('请填写参数标识、名称和值', 'error'); return; }
                try {
                    await App.api('/admin/params', { method: 'POST', body: f });
                    App.toast('参数已新增');
                    this.paramForm = { paramKey: '', paramName: '', paramValue: '', description: '' };
                    await this.loadTab();
                } catch (e) { App.toast(e.message, 'error'); }
            },
            async deleteParam(p) {
                if (!window.confirm('确认删除参数“' + p.paramKey + '”吗？')) return;
                try {
                    await App.api('/admin/params/' + encodeURIComponent(p.paramKey), { method: 'DELETE' });
                    App.toast('参数已删除');
                    await this.loadTab();
                } catch (e) { App.toast(e.message, 'error'); }
            }
        },
        template: `
        <div class="page-wrap admin-page">
            <div class="page-head">
                <div><h2>{{ tabTitle }}</h2><p class="muted">{{ tabSubtitle }}</p></div>
                <div class="head-actions"><button class="btn ghost" @click="loadTab">刷新</button></div>
            </div>
            <div v-if="loading" class="loading-box">正在加载…</div>
            <div v-else-if="error" class="empty-box"><p>{{ error }}</p><button class="btn ghost small" @click="loadTab">重新加载</button></div>
            <template v-else>
                <template v-if="tab === 'dashboard'">
                    <div class="stat-grid admin-stats">
                        <div class="stat-card"><span>在册儿童</span><b>{{ dashboard.children }}</b><em>不含已归档</em></div>
                        <div class="stat-card"><span>今日预约</span><b>{{ dashboard.todayAppointments }}</b><em>含就诊中</em></div>
                        <div class="stat-card"><span>候诊人数</span><b>{{ dashboard.waiting }}</b><em>等待或叫号中</em></div>
                        <div class="stat-card"><span>历史处方</span><b>{{ dashboard.prescriptions }}</b><em>已保存处方</em></div>
                        <div class="stat-card danger-stat"><span>今日硬拦截</span><b>{{ dashboard.blockedChecks }}</b><em>用药校验拦截</em></div>
                        <div class="stat-card warn-stat"><span>今日软提示</span><b>{{ dashboard.warnChecks }}</b><em>需医生确认</em></div>
                    </div>
                    <div class="card">
                        <div class="card-head"><h3>最近操作</h3><button class="btn text small" @click="$router.push('/admin/audit')">查看全部日志</button></div>
                        <div class="table-wrap">
                            <table class="table">
                                <thead><tr><th>时间</th><th>操作人</th><th>事件</th><th>对象</th><th>结果</th><th>说明</th></tr></thead>
                                <tbody>
                                <tr v-for="log in dashboard.recentAudits" :key="log.id">
                                    <td class="nowrap">{{ log.createdAt }}</td>
                                    <td>{{ log.operatorName || '系统' }}</td>
                                    <td>{{ eventLabel(log.eventType) }}</td>
                                    <td>{{ log.target || '—' }}</td>
                                    <td><span class="result-badge" :class="resultClass(log.result)">{{ log.result }}</span></td>
                                    <td class="detail-cell">{{ log.detail }}</td>
                                </tr>
                                </tbody>
                            </table>
                        </div>
                    </div>
                </template>
                <template v-else-if="tab === 'rules'">
                    <div class="search-bar">
                        <input v-model="ruleKeyword" class="search-input" placeholder="按药品编码、名称或规则编号查询" @keyup.enter="searchRules">
                        <button class="btn primary" @click="searchRules">查询</button>
                    </div>
                    <div class="card">
                        <div class="card-head">
                            <h3>药品剂量规则</h3>
                            <div class="head-actions">
                                <span class="muted small">共 {{ rules.length }} 条，演示版规则以说明书摘录为基础</span>
                                <button v-if="isSysAdmin" class="btn primary small" @click="openCreateRule">新增规则</button>
                            </div>
                        </div>
                        <div class="table-wrap">
                            <table class="table">
                                <thead><tr><th>药品</th><th>规则编号</th><th>适用月龄</th><th>剂量基准</th><th>每日上限</th><th>每日下限</th><th>版本</th><th>审核状态</th><th>操作</th></tr></thead>
                                <tbody>
                                <tr v-for="r in rules" :key="r.id">
                                    <td><strong>{{ r.drugName }}</strong><span class="muted small cell-sub">{{ r.drugCategory }} · {{ r.route }}</span></td>
                                    <td class="mono">{{ r.ruleNo }}</td>
                                    <td>{{ r.ageMin }}–{{ r.ageMax }} 月</td>
                                    <td>{{ r.doseBasisLabel }}</td>
                                    <td><b>{{ formatNum(r.doseMax) }}</b> {{ r.unit }}</td>
                                    <td>{{ formatNum(r.doseMin) }} {{ r.unit }}</td>
                                    <td>{{ r.version }}</td>
                                    <td><span class="result-badge" :class="r.reviewStatus === 1 ? 'ok' : r.reviewStatus === 2 ? 'bad' : 'warn'">{{ r.reviewStatusLabel }}</span></td>
                                    <td class="actions">
                                        <button class="btn ghost small" @click="openEdit(r)">编辑</button>
                                        <button v-if="isDeptAdmin && r.reviewStatus === 0" class="btn primary small" @click="reviewRule(r, true)">审核通过</button>
                                        <button v-if="isDeptAdmin && r.reviewStatus !== 1" class="btn danger-ghost small" @click="reviewRule(r, false)">退回</button>
                                        <button v-if="isSysAdmin" class="btn danger-ghost small" @click="deleteRule(r)">删除</button>
                                    </td>
                                </tr>
                                </tbody>
                            </table>
                        </div>
                    </div>
                    <p class="hint">剂量上限用于校验：日剂量超过上限但不超过 20% 为软提示，超过 20% 为硬拦截。</p>
                </template>
                <template v-else-if="tab === 'schedule'">
                    <div class="search-bar">
                        <input v-model="scheduleFrom" type="date" class="search-input">
                        <input v-model="scheduleTo" type="date" class="search-input">
                        <button class="btn primary" @click="loadTab">查询</button>
                        <button class="btn ghost" @click="resetScheduleRange">恢复默认日期</button>
                    </div>
                    <div v-if="scheduleError" class="form-error schedule-error">{{ scheduleError }}</div>
                    <div class="card">
                        <div class="card-head"><h3>新增或调整排班</h3><span class="muted small">仅维护本科室医生</span></div>
                        <div class="form-grid two">
                            <label class="form-field"><span>医生</span>
                                <select v-model="scheduleForm.doctorId" class="select">
                                    <option v-for="d in doctors" :key="d.id" :value="d.id">{{ d.doctorName }}</option>
                                </select>
                            </label>
                            <label class="form-field"><span>日期</span><input v-model="scheduleForm.date" type="date"></label>
                            <label class="form-field"><span>时段</span>
                                <select v-model="scheduleForm.period" class="select">
                                    <option v-for="p in periods" :key="p" :value="p">{{ p }}</option>
                                </select>
                            </label>
                            <label class="form-field"><span>号源总数</span><input v-model="scheduleForm.total" type="number" min="0" max="99"></label>
                        </div>
                        <div class="form-actions"><button class="btn primary" :disabled="scheduleSaving" @click="addSchedule">{{ scheduleSaving ? '保存中…' : '保存排班' }}</button></div>
                    </div>
                    <div class="card">
                        <div class="card-head"><h3>排班与号源</h3><span class="muted small">共 {{ schedules.length }} 个时段</span></div>
                        <div v-if="!schedules.length" class="empty-box"><p>所选日期暂无排班</p></div>
                        <div v-else class="table-wrap">
                            <table class="table">
                                <thead><tr><th>日期</th><th>医生</th><th>时段</th><th>总数</th><th>已约</th><th>剩余</th><th>调整总数</th><th>操作</th></tr></thead>
                                <tbody>
                                <tr v-for="s in schedules" :key="s.scheduleId">
                                    <td>{{ s.workDate }}</td>
                                    <td>{{ s.doctorName }}</td>
                                    <td>{{ s.period }}</td>
                                    <td>{{ s.total }}</td>
                                    <td>{{ s.total - (s.remain != null ? s.remain : s.total) }}</td>
                                    <td>{{ s.remain != null ? s.remain : '—' }}</td>
                                    <td><input v-model="s.editTotal" type="number" min="0" max="99" style="width:90px"></td>
                                    <td><button class="btn ghost small" @click="saveSlotTotal(s)">保存</button></td>
                                </tr>
                                </tbody>
                            </table>
                        </div>
                        <p class="hint">号源总数不能小于已占用数量；调整已预约时段时，系统会保留已占用号源，只调整剩余数量。</p>
                    </div>
                </template>
                <template v-else-if="tab === 'reports'">
                    <div class="search-bar">
                        <input v-model="reportFrom" type="date" class="search-input">
                        <input v-model="reportTo" type="date" class="search-input">
                        <button class="btn primary" @click="loadTab">查询</button>
                        <button class="btn ghost" @click="exportReport">导出 CSV</button>
                    </div>
                    <div class="card">
                        <div class="card-head"><h3>科室运行报表</h3><span class="muted small">{{ reportFrom }} 至 {{ reportTo }}</span></div>
                        <div v-if="!reportRows.length" class="empty-box"><p>暂无报表数据</p></div>
                        <div v-else class="table-wrap">
                            <table class="table">
                                <thead><tr><th>日期</th><th>新增儿童</th><th>预约数</th><th>就诊数</th><th>处方数</th><th>硬拦截</th><th>软提示</th></tr></thead>
                                <tbody>
                                <tr v-for="r in reportRows" :key="r.date">
                                    <td class="nowrap">{{ r.date }}</td>
                                    <td>{{ r.newChildren }}</td>
                                    <td>{{ r.appointments }}</td>
                                    <td>{{ r.visits }}</td>
                                    <td>{{ r.prescriptions }}</td>
                                    <td>{{ r.blockedChecks }}</td>
                                    <td>{{ r.warnChecks }}</td>
                                </tr>
                                <tr>
                                    <td><strong>合计</strong></td>
                                    <td><strong>{{ reportTotals.newChildren }}</strong></td>
                                    <td><strong>{{ reportTotals.appointments }}</strong></td>
                                    <td><strong>{{ reportTotals.visits }}</strong></td>
                                    <td><strong>{{ reportTotals.prescriptions }}</strong></td>
                                    <td><strong>{{ reportTotals.blockedChecks }}</strong></td>
                                    <td><strong>{{ reportTotals.warnChecks }}</strong></td>
                                </tr>
                                </tbody>
                            </table>
                        </div>
                    </div>
                </template>
                <template v-else-if="tab === 'audit'">
                    <div class="search-bar">
                        <select v-model="filterType" class="select filter-select"><option v-for="t in eventTypes" :key="t.value" :value="t.value">{{ t.label }}</option></select>
                        <input v-model="filterKeyword" class="search-input" placeholder="按操作人、对象或说明检索" @keyup.enter="searchAudit">
                        <button class="btn primary" @click="searchAudit">检索</button>
                    </div>
                    <div class="card">
                        <div class="card-head"><h3>操作日志</h3><span class="muted small">最近 {{ logs.length }} 条</span></div>
                        <div v-if="!logs.length" class="empty-box"><p>暂无日志</p></div>
                        <div v-else class="table-wrap">
                            <table class="table">
                                <thead><tr><th>时间</th><th>操作人</th><th>角色</th><th>事件</th><th>对象</th><th>结果</th><th>说明</th></tr></thead>
                                <tbody>
                                <tr v-for="log in logs" :key="log.id">
                                    <td class="nowrap">{{ log.createdAt }}</td>
                                    <td>{{ log.operatorName || '系统' }}</td>
                                    <td>{{ log.roleCode ? roleName(log.roleCode) : '—' }}</td>
                                    <td>{{ eventLabel(log.eventType) }}</td>
                                    <td>{{ log.target || '—' }}</td>
                                    <td><span class="result-badge" :class="resultClass(log.result)">{{ log.result }}</span></td>
                                    <td class="detail-cell">{{ log.detail }}</td>
                                </tr>
                                </tbody>
                            </table>
                        </div>
                    </div>
                </template>
                <template v-else-if="tab === 'users'">
                    <div class="card">
                        <div class="card-head">
                            <h3>账号列表</h3>
                            <div class="head-actions">
                                <span class="muted small">共 {{ users.length }} 个账号</span>
                                <button class="btn primary small" @click="openCreateUser">新增账号</button>
                            </div>
                        </div>
                        <div class="table-wrap">
                            <table class="table">
                                <thead><tr><th>账号</th><th>姓名</th><th>角色</th><th>科室</th><th>状态</th><th>注册时间</th><th>连续失败</th><th>锁定截止</th><th>操作</th></tr></thead>
                                <tbody>
                                <tr v-for="u in users" :key="u.id">
                                    <td class="mono">{{ u.username }}</td>
                                    <td>{{ u.realName }}</td>
                                    <td><span class="role-badge">{{ u.roleName }}</span></td>
                                    <td>{{ u.deptName || u.deptId }}</td>
                                    <td><span class="archive-badge" :class="u.status === 1 ? 'archive-1' : 'archive-2'">{{ u.statusLabel }}</span></td>
                                    <td class="nowrap">{{ u.createdAt || '—' }}</td>
                                    <td>{{ u.failedCount }}</td>
                                    <td>{{ u.lockedUntil || '—' }}</td>
                                    <td class="actions">
                                        <button class="btn ghost small" @click="openEditUser(u)">编辑</button>
                                        <button v-if="!isCurrentUser(u)" class="btn ghost small" @click="resetPassword(u)">重置密码</button>
                                        <button v-if="u.lockedUntil" class="btn ghost small" @click="unlockUser(u)">解锁</button>
                                        <button v-if="u.status !== 1" class="btn primary small" @click="activateUser(u)">启用</button>
                                        <button v-if="canDeactivate(u)" class="btn danger-ghost small"
                                                :disabled="deactivatingId === u.id" @click="deactivate(u)">
                                            {{ deactivatingId === u.id ? '注销中…' : '注销' }}
                                        </button>
                                    </td>
                                </tr>
                                </tbody>
                            </table>
                        </div>
                    </div>
                    <div class="section-head"><h3>角色权限与数据范围</h3></div>
                    <div class="role-grid">
                        <div v-for="g in roleGroups" :key="g.roleCode" class="role-card">
                            <div class="role-card-head"><strong>{{ g.roleName }}</strong><span class="muted small">{{ g.dataScope }}</span></div>
                            <div class="perm-list">
                                <span v-for="p in g.permissions" :key="p.permissionCode" class="perm-chip">{{ p.permissionName }}</span>
                            </div>
                        </div>
                    </div>
                </template>
                <template v-else-if="tab === 'settings'">
                    <div class="card">
                        <div class="card-head"><h3>系统字典</h3><span class="muted small">报告类型、提醒类型等枚举值</span></div>
                        <div class="table-wrap">
                            <table class="table">
                                <thead><tr><th>类型</th><th>编码</th><th>名称</th><th>排序</th><th>状态</th><th>操作</th></tr></thead>
                                <tbody>
                                <tr v-for="d in dicts" :key="d.id">
                                    <td class="mono">{{ d.dictType }}</td>
                                    <td class="mono">{{ d.dictCode }}</td>
                                    <td><input v-model="d.dictLabel" class="editor-input" style="width:140px"></td>
                                    <td><input v-model.number="d.sortNo" type="number" class="editor-input" style="width:70px"></td>
                                    <td><select v-model.number="d.status" class="editor-select" style="width:90px"><option :value="1">启用</option><option :value="0">停用</option></select></td>
                                    <td class="actions">
                                        <button class="btn ghost small" @click="saveDict(d)">保存</button>
                                        <button class="btn danger-ghost small" @click="deleteDict(d)">删除</button>
                                    </td>
                                </tr>
                                </tbody>
                            </table>
                        </div>
                        <div class="form-grid two">
                            <label class="form-field"><span>字典类型</span><input v-model="dictForm.dictType"></label>
                            <label class="form-field"><span>字典编码</span><input v-model="dictForm.dictCode"></label>
                            <label class="form-field"><span>字典名称</span><input v-model="dictForm.dictLabel"></label>
                            <label class="form-field"><span>排序</span><input v-model.number="dictForm.sortNo" type="number"></label>
                        </div>
                        <div class="form-actions"><button class="btn primary" @click="addDict">新增字典</button></div>
                    </div>
                    <div class="card">
                        <div class="card-head"><h3>系统参数</h3><span class="muted small">提醒天数、开关等运行参数</span></div>
                        <div v-if="!params.length" class="empty-box small"><p>暂无系统参数</p></div>
                        <div v-else class="table-wrap">
                            <table class="table">
                                <thead><tr><th>标识</th><th>名称</th><th>值</th><th>说明</th><th>更新时间</th><th>操作</th></tr></thead>
                                <tbody>
                                <tr v-for="p in params" :key="p.paramKey">
                                    <td class="mono">{{ p.paramKey }}</td>
                                    <td><input v-model="p.paramName" class="editor-input" style="width:130px"></td>
                                    <td><input v-model="p.paramValue" class="editor-input" style="width:110px"></td>
                                    <td><input v-model="p.description" class="editor-input" style="width:220px"></td>
                                    <td class="nowrap">{{ p.updatedAt }}</td>
                                    <td class="actions">
                                        <button class="btn ghost small" @click="saveParam(p)">保存</button>
                                        <button class="btn danger-ghost small" @click="deleteParam(p)">删除</button>
                                    </td>
                                </tr>
                                </tbody>
                            </table>
                        </div>
                        <div class="form-grid two">
                            <label class="form-field"><span>参数标识</span><input v-model="paramForm.paramKey" placeholder="如 followup_reminder_days"></label>
                            <label class="form-field"><span>参数名称</span><input v-model="paramForm.paramName"></label>
                            <label class="form-field"><span>参数值</span><input v-model="paramForm.paramValue"></label>
                            <label class="form-field"><span>说明</span><input v-model="paramForm.description"></label>
                        </div>
                        <div class="form-actions"><button class="btn primary" @click="addParam">新增参数</button></div>
                    </div>
                </template>
            </template>
            <div v-if="showUser && userEdit" class="modal-mask" @click.self="showUser = false">
                <div class="modal-card small-card">
                    <div class="modal-head"><h3>{{ userEdit.isNew ? '新增账号' : '编辑账号' }}</h3><button class="icon-btn small" @click="showUser = false">×</button></div>
                    <div class="modal-body">
                        <div class="form-grid two">
                            <label class="form-field"><span>账号</span><input v-model="userEdit.username" :disabled="!userEdit.isNew"></label>
                            <label class="form-field"><span>姓名</span><input v-model="userEdit.realName"></label>
                            <label class="form-field"><span>角色</span>
                                <select v-model="userEdit.roleCode" class="select" :disabled="!userEdit.isNew && isCurrentUser(userEdit)">
                                    <option value="PARENT">家长</option>
                                    <option value="NURSE">护士</option>
                                    <option value="DOCTOR">儿科医生</option>
                                    <option value="DEPT_ADMIN">科室管理员</option>
                                    <option value="SYS_ADMIN">系统管理员</option>
                                </select>
                            </label>
                            <label class="form-field"><span>科室</span>
                                <select v-model.number="userEdit.deptId" class="select">
                                    <option v-for="d in departments" :key="d.id" :value="d.id">{{ d.name }}</option>
                                </select>
                            </label>
                            <label v-if="userEdit.isNew" class="form-field span-2"><span>初始密码</span><input v-model="userEdit.password" type="password" placeholder="6–32 位"></label>
                        </div>
                        <p class="hint">角色和科室修改后，该账号原有登录会话会失效；至少保留一个可用的系统管理员账号。</p>
                    </div>
                    <div class="modal-foot"><button class="btn ghost" @click="showUser = false">取消</button><button class="btn primary" :disabled="userSaving" @click="saveUser">{{ userSaving ? '保存中…' : (userEdit.isNew ? '创建账号' : '保存修改') }}</button></div>
                </div>
            </div>
            <div v-if="showEdit && edit" class="modal-mask" @click.self="showEdit = false">
                <div class="modal-card small-card">
                    <div class="modal-head"><h3>{{ edit.isNew ? '新增药品规则' : '编辑药品规则' }}</h3><button class="icon-btn small" @click="showEdit = false">×</button></div>
                    <div class="modal-body">
                        <template v-if="edit.isNew">
                            <div class="form-grid two">
                                <label class="form-field"><span>药品</span>
                                    <select v-model="edit.drugCode" class="select" @change="onDrugChange">
                                        <option value="">请选择药品</option>
                                        <option v-for="d in drugs" :key="d.drugCode" :value="d.drugCode">{{ d.drugName }}（{{ d.drugCode }}）</option>
                                    </select>
                                </label>
                                <label class="form-field"><span>规则编号</span><input v-model="edit.ruleNo" placeholder="例如 R-IBU-02"></label>
                                <label class="form-field"><span>给药途径</span><input v-model="edit.route" disabled placeholder="选择药品后自动带出"></label>
                                <label class="form-field"><span>剂量基准</span>
                                    <select v-model="edit.doseBasis" class="select">
                                        <option value="weight">按体重</option>
                                        <option value="age">按年龄</option>
                                    </select>
                                </label>
                            </div>
                        </template>
                        <template v-else>
                            <div class="edit-rule-title"><strong>{{ edit.drugName }}</strong><span class="mono small">{{ edit.ruleNo }}</span></div>
                            <p class="hint">给药途径：{{ edit.route }} · 剂量基准：{{ edit.doseBasisLabel }}</p>
                        </template>
                        <div class="form-grid two">
                            <label class="form-field"><span>适用月龄下限</span><input v-model="edit.ageMin" type="number"></label>
                            <label class="form-field"><span>适用月龄上限</span><input v-model="edit.ageMax" type="number"></label>
                            <label class="form-field"><span>每日上限（{{ edit.unit || '单位' }}）</span><input v-model="edit.doseMax" type="number" step="0.01"></label>
                            <label class="form-field"><span>每日下限（{{ edit.unit || '单位' }}）</span><input v-model="edit.doseMin" type="number" step="0.01"></label>
                            <label class="form-field"><span>规则版本</span><input v-model="edit.version"></label>
                            <label class="form-field span-2"><span>备注</span><input v-model="edit.note"></label>
                        </div>
                        <p class="hint">药品、规则编号、给药途径和剂量基准在创建后不可修改；新增、修改、删除都会写入审计日志，医生端下一次校验即使用新规则。</p>
                    </div>
                    <div class="modal-foot"><button class="btn ghost" @click="showEdit = false">取消</button><button class="btn primary" :disabled="saving" @click="saveRule">{{ saving ? '保存中…' : (edit.isNew ? '新增规则' : '保存修改') }}</button></div>
                </div>
            </div>
        </div>
        `
    };
})();
