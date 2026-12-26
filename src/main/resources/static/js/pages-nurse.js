(function () {
    window.PageComponents = window.PageComponents || {};
    const C = window.PageComponents;

    C.NurseWorkbench = {
        data() {
            return {
                workbench: null, loading: true, error: '', showSignin: false, signinTarget: null,
                signinForm: { temperature: '', heartRate: '', respRate: '', triageLevel: 3, note: '' }, signing: false
            };
        },
        computed: {
            appointments() { return this.workbench ? this.workbench.appointments : []; },
            counts() { return this.workbench ? this.workbench.counts : { pending: 0, signed: 0, inProgress: 0, done: 0 }; },
            queueGroups() {
                const groups = {};
                this.appointments.forEach(a => {
                    if (!a.queueNo || a.status === 4) return;
                    if (!groups[a.doctorId]) {
                        groups[a.doctorId] = { doctorId: a.doctorId, doctorName: a.doctorName, current: null, waiting: [], skipped: [] };
                    }
                    const g = groups[a.doctorId];
                    if (a.queueStatus === 1) g.current = a;
                    else if (a.queueStatus === 0) g.waiting.push(a);
                    else if (a.queueStatus === 3) g.skipped.push(a);
                });
                return Object.values(groups).filter(g => g.current || g.waiting.length || g.skipped.length).map(g => {
                    g.waiting.sort((x, y) => {
                        const lx = x.triageLevel == null ? 4 : x.triageLevel;
                        const ly = y.triageLevel == null ? 4 : y.triageLevel;
                        return lx - ly || x.queueNo - y.queueNo;
                    });
                    g.skipped.sort((x, y) => x.queueNo - y.queueNo);
                    return g;
                });
            }
        },
        mounted() { this.load(); },
        methods: {
            async load() {
                this.loading = true; this.error = '';
                try { this.workbench = await App.api('/nurse/workbench'); }
                catch (e) { this.error = e.message; }
                finally { this.loading = false; }
            },
            openSignin(appt) {
                this.signinTarget = appt;
                this.signinForm = { temperature: '', heartRate: '', respRate: '', triageLevel: 3, note: '' };
                this.showSignin = true;
            },
            numOrNull(v) {
                if (v === '' || v === null || v === undefined) return null;
                const n = Number(v); return isNaN(n) ? null : n;
            },
            async doSignin() {
                if (!this.signinTarget) return;
                this.signing = true;
                try {
                    const body = {
                        temperature: this.numOrNull(this.signinForm.temperature),
                        heartRate: this.numOrNull(this.signinForm.heartRate),
                        respRate: this.numOrNull(this.signinForm.respRate),
                        triageLevel: Number(this.signinForm.triageLevel),
                        note: this.signinForm.note
                    };
                    const result = await App.api('/appointments/' + this.signinTarget.appointmentId + '/signin', { method: 'POST', body });
                    App.toast('签到成功，排队号 ' + result.queueNo);
                    this.showSignin = false; this.signinTarget = null;
                    await this.load();
                } catch (e) { App.toast(e.message, 'error'); }
                finally { this.signing = false; }
            },
            openArchive(appt) {
                this.$router.push({ path: '/archives', query: { keyword: appt.childName } });
            },
            async callNext(group) {
                try {
                    const result = await App.api('/queue/next', { method: 'POST', body: { doctorId: group.doctorId } });
                    App.toast(result.message + '：' + result.childName);
                    await this.load();
                    await this.$nextTick();
                    const current = this.$el.querySelector('.queue-current-row');
                    if (current) current.scrollIntoView({ block: 'center', behavior: 'smooth' });
                } catch (e) { App.toast(e.message, 'error'); }
            },
            async skipQueue(q) {
                try {
                    const result = await App.api('/queue/' + q.queueRecordId + '/skip', { method: 'POST' });
                    App.toast(result.message);
                    await this.load();
                } catch (e) { App.toast(e.message, 'error'); }
            },
            async requeue(q) {
                try {
                    const result = await App.api('/queue/' + q.queueRecordId + '/requeue', { method: 'POST' });
                    App.toast(result.message);
                    await this.load();
                } catch (e) { App.toast(e.message, 'error'); }
            }
        },
        template: `
        <div class="page-wrap nurse-workbench">
            <div class="page-head">
                <div><h2>护士工作台</h2><p class="muted">{{ workbench ? workbench.date : '' }} · 今日签到、分诊与候诊队列</p></div>
                <div class="head-actions"><button class="btn ghost" @click="load">刷新</button><button class="btn primary" @click="$router.push('/archives')">儿童档案</button></div>
            </div>
            <div v-if="loading && !workbench" class="loading-box">正在加载今日工作台…</div>
            <div v-else-if="error" class="empty-box"><p>{{ error }}</p><button class="btn ghost small" @click="load">重新加载</button></div>
            <template v-else>
                <div class="stat-grid">
                    <div class="stat-card"><span>待就诊</span><b>{{ counts.pending }}</b><em>等待签到</em></div>
                    <div class="stat-card"><span>已签到</span><b>{{ counts.signed }}</b><em>等待接诊</em></div>
                    <div class="stat-card"><span>就诊中</span><b>{{ counts.inProgress }}</b><em>正在诊室</em></div>
                    <div class="stat-card"><span>已完成</span><b>{{ counts.done }}</b><em>今日完成</em></div>
                </div>
                <div class="card queue-board-card">
                    <div class="card-head"><h3>候诊队列</h3><span class="muted small">按分诊级别与签到顺序</span></div>
                    <div v-if="!queueGroups.length" class="empty-box small"><p>今日暂无候诊队列记录</p></div>
                    <div class="queue-board">
                        <div v-for="g in queueGroups" :key="g.doctorId" class="queue-group">
                            <div class="queue-head">
                                <strong>{{ g.doctorName }}</strong>
                                <button class="btn primary small" :disabled="!!g.current || !g.waiting.length" @click="callNext(g)">下一位</button>
                            </div>
                            <div class="queue-section">
                                <div class="queue-section-title">当前叫号</div>
                                <div v-if="g.current" class="queue-current queue-current-row">
                                    <span>No.{{ g.current.queueNo }} · {{ g.current.childName }}</span>
                                    <em>{{ g.current.status === 3 ? '就诊中' : '已叫号' }}</em>
                                    <button v-if="g.current.status === 2" class="btn text small danger-text" @click="skipQueue(g.current)">过号</button>
                                </div>
                                <span v-else class="muted small">暂无叫号，点击“下一位”开始叫号</span>
                            </div>
                            <div class="queue-section">
                                <div class="queue-section-title">候诊中 <span class="muted small">（{{ g.waiting.length }} 人）</span></div>
                                <div v-if="!g.waiting.length" class="muted small">暂无候诊患者</div>
                                <div v-else class="queue-list">
                                    <span v-for="q in g.waiting" :key="q.queueRecordId" class="queue-chip waiting">
                                        No.{{ q.queueNo }} {{ q.childName }} · {{ q.triageLabel }}
                                        <button class="btn text small danger-text" @click="skipQueue(q)">过号</button>
                                    </span>
                                </div>
                            </div>
                            <div class="queue-section">
                                <div class="queue-section-title">已过号 <span class="muted small">（{{ g.skipped.length }} 人）</span></div>
                                <div v-if="!g.skipped.length" class="muted small">暂无过号记录</div>
                                <div v-else class="queue-list">
                                    <span v-for="q in g.skipped" :key="q.queueRecordId" class="queue-chip skipped">
                                        已过号 No.{{ q.queueNo }} {{ q.childName }}
                                        <button class="btn text small" @click="requeue(q)">重新候诊</button>
                                    </span>
                                </div>
                            </div>
                        </div>
                    </div>
                </div>
                <div class="card">
                    <div class="card-head"><h3>今日预约与候诊</h3><span class="muted small">共 {{ appointments.length }} 人</span></div>
                    <div v-if="!appointments.length" class="empty-box"><p>今日暂无预约</p></div>
                    <div v-else class="table-wrap">
                        <table class="table">
                            <thead><tr><th>时段</th><th>儿童</th><th>过敏提示</th><th>医生</th><th>排队</th><th>状态</th><th>操作</th></tr></thead>
                            <tbody>
                            <tr v-for="a in appointments" :key="a.appointmentId">
                                <td>{{ a.period }}</td>
                                <td><strong>{{ a.childName }}</strong><span class="muted small cell-sub">{{ a.sexLabel }} · {{ a.ageText }}</span></td>
                                <td>
                                    <template v-if="a.allergies && a.allergies.length">
                                        <span v-for="al in a.allergies" :key="al.allergen" class="allergy-tag mini" :class="al.severity === 2 ? 'danger' : 'warn'">{{ al.allergen }}</span>
                                    </template>
                                    <span v-else class="muted small">无</span>
                                </td>
                                <td>{{ a.doctorName }}</td>
                                <td>
                                    <template v-if="a.queueNo"><b>No.{{ a.queueNo }}</b><span class="muted small cell-sub">{{ a.triageLabel }}</span></template>
                                    <span v-else class="muted small">—</span>
                                </td>
                                <td><span class="status-badge" :class="'apt-' + a.status">{{ a.statusLabel }}</span></td>
                                <td class="actions">
                                    <button v-if="a.status === 1" class="btn primary small" @click="openSignin(a)">签到 / 分诊</button>
                                    <button class="btn ghost small" @click="openArchive(a)">档案</button>
                                </td>
                            </tr>
                            </tbody>
                        </table>
                    </div>
                </div>
            </template>
            <div v-if="showSignin" class="modal-mask" @click.self="showSignin = false">
                <div class="modal-card">
                    <div class="modal-head"><h3>签到与分诊 · {{ signinTarget ? signinTarget.childName : '' }}</h3><button class="icon-btn small" @click="showSignin = false">×</button></div>
                    <div class="modal-body">
                        <div class="form-grid three">
                            <label class="form-field"><span>体温（℃）</span><input v-model="signinForm.temperature" type="number" step="0.1" placeholder="36.8"></label>
                            <label class="form-field"><span>心率（次/分）</span><input v-model="signinForm.heartRate" type="number" placeholder="100"></label>
                            <label class="form-field"><span>呼吸（次/分）</span><input v-model="signinForm.respRate" type="number" placeholder="24"></label>
                            <label class="form-field"><span>分诊级别</span><select v-model="signinForm.triageLevel" class="select"><option :value="1">一级（危重）</option><option :value="2">二级（紧急）</option><option :value="3">三级（急症）</option><option :value="4">四级（非急症）</option></select></label>
                            <label class="form-field span-2"><span>备注</span><input v-model="signinForm.note" placeholder="例如：咽痛伴低热"></label>
                        </div>
                        <p class="hint">签到后该儿童进入候诊队列，医生可在工作台开始接诊。</p>
                    </div>
                    <div class="modal-foot"><button class="btn ghost" @click="showSignin = false">取消</button><button class="btn primary" :disabled="signing" @click="doSignin">{{ signing ? '签到中…' : '确认签到' }}</button></div>
                </div>
            </div>
        </div>
        `
    };

    C.Archives = {
        data() {
            return {
                user: App.store.user || {}, keyword: '', list: [], loading: true, error: '',
                showCreate: false, creating: false,
                form: { name: '', sex: 'M', birthDate: '', birthWeek: '', guardianName: '', guardianPhone: '', heightCm: '', weightKg: '', allergies: [], histories: [] },
                candidates: [], showDedupe: false, detail: null, showDetail: false,
                showStatus: false, statusTarget: 0, statusReason: '', statusSaving: false,
                showSupplement: false, supplementSaving: false,
                supplement: { type: 'allergy', allergen: '', severity: 1, source: '医生补充',
                    disease: '', diagDate: '', note: '' }
            };
        },
        computed: {
            canCreate() { return ['NURSE', 'SYS_ADMIN'].includes(this.user.roleCode); },
            canStatus() { return ['NURSE', 'SYS_ADMIN'].includes(this.user.roleCode); },
            canSupplement() { return ['NURSE', 'DOCTOR'].includes(this.user.roleCode); }
        },
        mounted() {
            if (this.$route.query.keyword) this.keyword = this.$route.query.keyword;
            this.load();
        },
        methods: {
            async load() {
                this.loading = true; this.error = '';
                try { this.list = await App.api('/archives?keyword=' + encodeURIComponent(this.keyword || '')); }
                catch (e) { this.error = e.message; }
                finally { this.loading = false; }
            },
            search() { this.load(); },
            resetForm() {
                this.form = { name: '', sex: 'M', birthDate: '', birthWeek: '', guardianName: '', guardianPhone: '', heightCm: '', weightKg: '', allergies: [], histories: [] };
                this.candidates = []; this.showDedupe = false;
            },
            openCreate() { this.resetForm(); this.showCreate = true; },
            addAllergy() { this.form.allergies.push({ allergen: '', severity: 1, source: '门诊录入' }); },
            addHistory() { this.form.histories.push({ disease: '', diagDate: '', note: '' }); },
            numOrNull(v) { if (v === '' || v === null || v === undefined) return null; const n = Number(v); return isNaN(n) ? null : n; },
            payload(force) {
                return {
                    name: this.form.name, sex: this.form.sex, birthDate: this.form.birthDate,
                    birthWeek: this.numOrNull(this.form.birthWeek),
                    guardianName: this.form.guardianName, guardianPhone: this.form.guardianPhone,
                    heightCm: this.numOrNull(this.form.heightCm), weightKg: this.numOrNull(this.form.weightKg),
                    allergies: this.form.allergies, histories: this.form.histories, force: !!force
                };
            },
            async submitCreate() {
                if (!this.form.name || !this.form.birthDate || !this.form.guardianName || !this.form.guardianPhone) {
                    App.toast('请填写姓名、出生日期、监护人姓名和手机号', 'error'); return;
                }
                this.creating = true;
                try {
                    this.candidates = await App.api('/archives/dedupe', {
                        method: 'POST',
                        body: { name: this.form.name, sex: this.form.sex, birthDate: this.form.birthDate, guardianPhone: this.form.guardianPhone }
                    });
                    if (this.candidates.length) { this.showDedupe = true; return; }
                    await this.createArchive(false);
                } catch (e) { App.toast(e.message, 'error'); }
                finally { this.creating = false; }
            },
            async createArchive(force) {
                this.creating = true;
                try {
                    const key = (window.crypto && crypto.randomUUID) ? crypto.randomUUID() : (Date.now() + '-' + Math.random());
                    const result = await App.api('/archives', {
                        method: 'POST', headers: { 'Idempotency-Key': key }, body: this.payload(force)
                    });
                    this.showDedupe = false; this.showCreate = false;
                    App.toast('建档成功，档案号 ' + result.archiveNo);
                    this.detail = result; this.showDetail = true;
                    await this.load();
                } catch (e) { App.toast(e.message, 'error'); }
                finally { this.creating = false; }
            },
            async openDetail(id) {
                try {
                    this.detail = await App.api('/archives/' + id);
                    this.showDetail = true; this.showDedupe = false; this.showCreate = false;
                } catch (e) { App.toast(e.message, 'error'); }
            },
            async openSupplementFromList(c) {
                if (c.status === 2) {
                    App.toast('已归档档案不可补充，请先确认档案状态', 'error');
                    return;
                }
                await this.openDetail(c.id);
                if (this.detail && this.detail.status !== 2) this.openSupplement();
            },
            closeDetail() { this.showDetail = false; },
            openStatus(target) { this.statusTarget = target; this.statusReason = ''; this.showStatus = true; },
            openSupplement() {
                this.supplement = { type: 'allergy', allergen: '', severity: 1, source: '医生补充',
                    disease: '', diagDate: '', note: '' };
                this.showSupplement = true;
            },
            async saveSupplement() {
                if (!this.detail) return;
                const s = this.supplement;
                if (s.type === 'allergy') {
                    if (!s.allergen || !String(s.allergen).trim()) { App.toast('请填写过敏原', 'error'); return; }
                } else if (!s.disease || !String(s.disease).trim()) {
                    App.toast('请填写疾病名称', 'error'); return;
                }
                this.supplementSaving = true;
                try {
                    if (s.type === 'allergy') {
                        this.detail = await App.api('/archives/' + this.detail.id + '/allergies', {
                            method: 'POST', body: { allergen: s.allergen, severity: Number(s.severity), source: s.source }
                        });
                    } else {
                        this.detail = await App.api('/archives/' + this.detail.id + '/histories', {
                            method: 'POST', body: { disease: s.disease, diagDate: s.diagDate, note: s.note }
                        });
                    }
                    this.showSupplement = false;
                    App.toast('档案已补充');
                } catch (e) { App.toast(e.message, 'error'); }
                finally { this.supplementSaving = false; }
            },
            async changeStatus() {
                if (!this.detail) return;
                this.statusSaving = true;
                try {
                    this.detail = await App.api('/archives/' + this.detail.id + '/status', {
                        method: 'POST', body: { status: this.statusTarget, reason: this.statusReason }
                    });
                    this.showStatus = false;
                    App.toast('档案状态已更新');
                    await this.load();
                } catch (e) { App.toast(e.message, 'error'); }
                finally { this.statusSaving = false; }
            },
            statusText(s) { return ['待完善', '已建档', '已归档'][s] || '未知'; }
        },
        template: `
        <div class="page-wrap archives-page">
            <div class="page-head">
                <div><h2>儿童档案</h2><p class="muted">以儿童为主键的长期健康档案，支持建档查重与状态流转</p></div>
                <div class="head-actions"><button v-if="canCreate" class="btn primary" @click="openCreate">＋ 新建档案</button></div>
            </div>
            <div class="search-bar">
                <input v-model="keyword" class="search-input" placeholder="输入姓名或档案号检索" @keyup.enter="search">
                <button class="btn primary" @click="search">检索</button>
            </div>
            <div class="card">
                <div v-if="loading" class="loading-box">正在加载档案…</div>
                <div v-else-if="error" class="empty-box"><p>{{ error }}</p><button class="btn ghost small" @click="load">重新加载</button></div>
                <div v-else-if="!list.length" class="empty-box"><p>没有找到符合条件的档案</p></div>
                <div v-else class="table-wrap">
                    <table class="table">
                        <thead><tr><th>档案号</th><th>姓名</th><th>性别</th><th>年龄</th><th>监护人</th><th>联系电话</th><th>状态</th><th>操作</th></tr></thead>
                        <tbody>
                        <tr v-for="c in list" :key="c.id">
                            <td class="mono">{{ c.archiveNo }}</td>
                            <td><strong>{{ c.name }}</strong></td>
                            <td>{{ c.sexLabel }}</td>
                            <td>{{ c.ageText }}</td>
                            <td>{{ c.guardianName || '—' }}</td>
                            <td>{{ c.guardianPhone || '—' }}</td>
                            <td><span class="archive-badge" :class="'archive-' + c.status">{{ c.statusLabel }}</span></td>
                            <td class="actions">
                                <button class="btn ghost small" @click="openDetail(c.id)">查看档案</button>
                                <button v-if="canSupplement" class="btn primary small" :disabled="c.status === 2"
                                        :title="c.status === 2 ? '已归档档案不可补充' : '补充过敏史或既往病史'"
                                        @click="openSupplementFromList(c)">补充档案</button>
                            </td>
                        </tr>
                        </tbody>
                    </table>
                </div>
            </div>
            <div v-if="showCreate" class="modal-mask" @click.self="showCreate = false">
                <div class="modal-card wide">
                    <div class="modal-head"><h3>新建儿童档案</h3><button class="icon-btn small" @click="showCreate = false">×</button></div>
                    <div class="modal-body">
                        <div class="form-section-title">基本信息</div>
                        <div class="form-grid three">
                            <label class="form-field"><span>姓名 *</span><input v-model="form.name" placeholder="儿童姓名"></label>
                            <label class="form-field"><span>性别 *</span><select v-model="form.sex" class="select"><option value="M">男</option><option value="F">女</option></select></label>
                            <label class="form-field"><span>出生日期 *</span><input v-model="form.birthDate" type="date"></label>
                            <label class="form-field"><span>出生孕周</span><input v-model="form.birthWeek" type="number" placeholder="例如 39"></label>
                            <label class="form-field"><span>监护人姓名 *</span><input v-model="form.guardianName" placeholder="监护人姓名"></label>
                            <label class="form-field"><span>监护人手机号 *</span><input v-model="form.guardianPhone" placeholder="11 位手机号"></label>
                            <label class="form-field"><span>身高（cm）</span><input v-model="form.heightCm" type="number" step="0.1" placeholder="可选"></label>
                            <label class="form-field"><span>体重（kg）</span><input v-model="form.weightKg" type="number" step="0.01" placeholder="可选"></label>
                        </div>
                        <div class="form-section-title">过敏史 <button class="btn text small" type="button" @click="addAllergy">＋ 添加</button></div>
                        <div v-if="!form.allergies.length" class="muted small">暂无过敏史，可点击添加</div>
                        <div v-for="(a, i) in form.allergies" :key="'a' + i" class="editor-row">
                            <input v-model="a.allergen" class="editor-input" placeholder="过敏原，如 阿莫西林">
                            <select v-model.number="a.severity" class="select editor-select"><option :value="1">慎用</option><option :value="2">禁用</option></select>
                            <input v-model="a.source" class="editor-input" placeholder="来源">
                            <button class="icon-btn small" type="button" @click="form.allergies.splice(i, 1)">×</button>
                        </div>
                        <div class="form-section-title">既往病史 <button class="btn text small" type="button" @click="addHistory">＋ 添加</button></div>
                        <div v-if="!form.histories.length" class="muted small">暂无既往病史</div>
                        <div v-for="(h, i) in form.histories" :key="'h' + i" class="editor-row">
                            <input v-model="h.disease" class="editor-input" placeholder="疾病名称">
                            <input v-model="h.diagDate" type="date" class="editor-input">
                            <input v-model="h.note" class="editor-input" placeholder="备注">
                            <button class="icon-btn small" type="button" @click="form.histories.splice(i, 1)">×</button>
                        </div>
                    </div>
                    <div class="modal-foot"><button class="btn ghost" @click="showCreate = false">取消</button><button class="btn primary" :disabled="creating" @click="submitCreate">{{ creating ? '处理中…' : '保存并查重' }}</button></div>
                </div>
            </div>
            <div v-if="showDedupe" class="modal-mask" @click.self="showDedupe = false">
                <div class="modal-card">
                    <div class="modal-head"><h3>发现疑似重复档案</h3><button class="icon-btn small" @click="showDedupe = false">×</button></div>
                    <div class="modal-body">
                        <p class="hint">系统按姓名、性别、出生日期（相差不超过 1 天）与监护人手机号后四位计算相似度，请确认是否为同一儿童。</p>
                        <div v-for="c in candidates" :key="c.id" class="candidate-row">
                            <div class="candidate-main"><strong>{{ c.name }}</strong><span class="muted small">{{ c.sexLabel }} · {{ c.birthDate }} · {{ c.guardianName }}</span><span class="mono small">{{ c.archiveNo }}</span></div>
                            <div class="candidate-score"><b>{{ c.score }}</b><span>相似分</span></div>
                            <button class="btn ghost small" @click="openDetail(c.id)">查看档案</button>
                        </div>
                        <p class="hint">如果确认不是同一儿童，请选择“仍然新建”。</p>
                    </div>
                    <div class="modal-foot"><button class="btn ghost" @click="showDedupe = false">返回修改</button><button class="btn primary" :disabled="creating" @click="createArchive(true)">仍然新建</button></div>
                </div>
            </div>
            <div v-if="showDetail && detail" class="modal-mask" @click.self="closeDetail">
                <div class="modal-card wide">
                    <div class="modal-head"><h3>{{ detail.name }} · 儿童档案</h3><button class="icon-btn small" @click="closeDetail">×</button></div>
                    <div class="modal-body">
                        <div class="profile-banner">
                            <div class="child-avatar" :class="detail.sex === 'F' ? 'girl' : 'boy'">{{ detail.name.slice(0, 1) }}</div>
                            <div><strong>{{ detail.name }}</strong><p class="muted small">{{ detail.sexLabel }} · {{ detail.ageText }} · 档案号 {{ detail.archiveNo }}</p></div>
                            <span class="archive-badge" :class="'archive-' + detail.status">{{ detail.statusLabel }}</span>
                        </div>
                        <div v-if="canSupplement" class="form-actions">
                            <span v-if="detail.status === 2" class="muted small">已归档档案不可补充</span>
                            <button class="btn primary small" :disabled="detail.status === 2" @click="openSupplement">补充档案</button>
                        </div>
                        <div class="detail-grid">
                            <div><span>出生日期</span><b>{{ detail.birthDate }}</b></div>
                            <div><span>出生孕周</span><b>{{ detail.birthWeek ? detail.birthWeek + ' 周' : '—' }}</b></div>
                            <div><span>监护人</span><b>{{ detail.guardianName || '—' }}</b></div>
                            <div><span>联系电话</span><b>{{ detail.guardianPhone || '—' }}</b></div>
                            <div><span>最近身高</span><b>{{ detail.heightCm || '—' }} cm</b></div>
                            <div><span>最近体重</span><b>{{ detail.weightKg || '—' }} kg</b></div>
                        </div>
                        <div class="form-section-title">过敏史</div>
                        <div v-if="detail.allergies && detail.allergies.length" class="allergy-line">
                            <span v-for="a in detail.allergies" :key="a.id" class="allergy-tag" :class="a.severity === 2 ? 'danger' : 'warn'">{{ a.allergen }} · {{ a.severity === 2 ? '禁用' : '慎用' }}</span>
                        </div>
                        <div v-else class="muted small">暂无过敏史</div>
                        <div class="form-section-title">既往病史</div>
                        <div v-if="detail.medicalHistory && detail.medicalHistory.length">
                            <div v-for="h in detail.medicalHistory" :key="h.id" class="history-line"><b>{{ h.disease }}</b><span>{{ h.diagDate || '' }} {{ h.note || '' }}</span></div>
                        </div>
                        <div v-else class="muted small">暂无既往病史</div>
                        <div class="form-section-title">近期就诊</div>
                        <div v-if="detail.visits && detail.visits.length">
                            <div v-for="v in detail.visits" :key="v.id" class="history-line"><b>{{ v.visitTime }}</b><span>{{ v.diagnosis || '—' }} · {{ v.doctorName }}</span></div>
                        </div>
                        <div v-else class="muted small">暂无就诊记录</div>
                    </div>
                    <div class="modal-foot">
                        <button v-if="canStatus && detail.status === 0" class="btn ghost" @click="openStatus(2)">归档</button>
                        <button v-if="canStatus && detail.status === 0" class="btn primary" @click="openStatus(1)">设为已建档</button>
                        <button v-if="canStatus && detail.status === 1" class="btn ghost" @click="openStatus(2)">归档</button>
                        <button class="btn ghost" @click="closeDetail">关闭</button>
                    </div>
                </div>
            </div>
            <div v-if="showSupplement && detail" class="modal-mask" @click.self="showSupplement = false">
                <div class="modal-card small-card">
                    <div class="modal-head"><h3>补充档案 · {{ detail.name }}</h3><button class="icon-btn small" @click="showSupplement = false">×</button></div>
                    <div class="modal-body">
                        <label class="form-field"><span>补充类型</span>
                            <select v-model="supplement.type" class="select">
                                <option value="allergy">过敏史</option>
                                <option value="history">既往病史</option>
                            </select>
                        </label>
                        <template v-if="supplement.type === 'allergy'">
                            <label class="form-field"><span>过敏原</span><input v-model="supplement.allergen" placeholder="例如 阿莫西林"></label>
                            <div class="form-grid two">
                                <label class="form-field"><span>严重程度</span>
                                    <select v-model.number="supplement.severity" class="select">
                                        <option :value="1">慎用</option>
                                        <option :value="2">禁用</option>
                                    </select>
                                </label>
                                <label class="form-field"><span>来源</span><input v-model="supplement.source" placeholder="医生补充"></label>
                            </div>
                        </template>
                        <template v-else>
                            <label class="form-field"><span>疾病名称</span><input v-model="supplement.disease" placeholder="例如 支气管哮喘"></label>
                            <label class="form-field"><span>诊断日期</span><input v-model="supplement.diagDate" type="date"></label>
                            <label class="form-field"><span>备注</span><input v-model="supplement.note" placeholder="可选"></label>
                        </template>
                        <p class="hint">补充后立即更新档案并写入审计日志。</p>
                    </div>
                    <div class="modal-foot"><button class="btn ghost" @click="showSupplement = false">取消</button><button class="btn primary" :disabled="supplementSaving" @click="saveSupplement">{{ supplementSaving ? '保存中…' : '保存补充' }}</button></div>
                </div>
            </div>
            <div v-if="showStatus" class="modal-mask" @click.self="showStatus = false">
                <div class="modal-card small-card">
                    <div class="modal-head"><h3>变更档案状态</h3><button class="icon-btn small" @click="showStatus = false">×</button></div>
                    <div class="modal-body">
                        <p>将档案状态变更为 <b>{{ statusText(statusTarget) }}</b></p>
                        <label class="form-field"><span>变更原因</span><input v-model="statusReason" placeholder="例如：监护人信息已补齐 / 儿童迁出"></label>
                    </div>
                    <div class="modal-foot"><button class="btn ghost" @click="showStatus = false">取消</button><button class="btn primary" :disabled="statusSaving" @click="changeStatus">{{ statusSaving ? '保存中…' : '确认变更' }}</button></div>
                </div>
            </div>
        </div>
        `
    };

    C.StaffGrowth = {
        data() {
            return {
                children: [], selectedChildId: null, indicator: 'height', data: null, loading: true, error: '',
                indicators: [{ key: 'height', label: '身高' }, { key: 'weight', label: '体重' }, { key: 'head', label: '头围' }],
                showRecord: false, saving: false, recordForm: { measureDate: App.todayStr(), heightCm: '', weightKg: '', headCm: '' }
            };
        },
        computed: {
            latest() { return this.data ? this.data.latest : null; },
            latestRecord() { return this.data ? this.data.latestRecord : null; },
            records() { return this.data ? this.data.points.slice().reverse() : []; },
            indicatorLabel() { return this.indicators.find(i => i.key === this.indicator).label; }
        },
        mounted() {
            this._resizeHandler = () => { if (this._chart) this._chart.resize(); };
            window.addEventListener('resize', this._resizeHandler);
            this.loadChildren();
        },
        beforeUnmount() {
            window.removeEventListener('resize', this._resizeHandler);
            if (this._chart) { this._chart.dispose(); this._chart = null; }
        },
        methods: {
            async loadChildren() {
                this.loading = true; this.error = '';
                try {
                    this.children = await App.api('/children');
                    if (!this.selectedChildId && this.children.length) this.selectedChildId = this.children[0].id;
                    await this.loadCurve();
                } catch (e) { this.error = e.message; }
                finally { this.loading = false; }
            },
            async selectChild(id) { this.selectedChildId = Number(id); await this.loadCurve(); },
            async selectIndicator(indicator) { if (this.indicator === indicator) return; this.indicator = indicator; await this.loadCurve(); },
            async loadCurve() {
                if (!this.selectedChildId) return;
                this.loading = true;
                try {
                    this.data = await App.api('/growth/children/' + this.selectedChildId + '/curve?indicator=' + this.indicator);
                    await this.$nextTick(); this.renderChart();
                } catch (e) { App.toast(e.message, 'error'); }
                finally { this.loading = false; }
            },
            renderChart() {
                if (!this.data || !this.$refs.chart) return;
                if (!this._chart) this._chart = echarts.init(this.$refs.chart);
                const data = this.data;
                const refData = list => list.map(p => [Number(p.month), Number(p.value)]);
                this._chart.setOption({
                    color: ['#9DD6D1', '#12726B', '#9DD6D1', '#3A7BD5'],
                    tooltip: { trigger: 'axis' },
                    legend: { data: ['P3', 'P50', 'P97', '儿童实测'], top: 0, textStyle: { color: '#646A73', fontSize: 12 } },
                    grid: { left: 48, right: 24, top: 40, bottom: 32 },
                    xAxis: { type: 'value', name: '月龄', min: 0, max: data.maxMonth, nameTextStyle: { color: '#9AA1AB' }, axisLabel: { color: '#8A919A' }, splitLine: { lineStyle: { color: '#F0F2F5' } } },
                    yAxis: { type: 'value', name: data.unit, scale: true, nameTextStyle: { color: '#9AA1AB' }, axisLabel: { color: '#8A919A' }, splitLine: { lineStyle: { color: '#F0F2F5' } } },
                    series: [
                        { name: 'P3', type: 'line', symbol: 'none', smooth: true, data: refData(data.standards.p3), lineStyle: { width: 1.5, type: 'dashed' } },
                        { name: 'P50', type: 'line', symbol: 'none', smooth: true, data: refData(data.standards.p50), lineStyle: { width: 2 } },
                        { name: 'P97', type: 'line', symbol: 'none', smooth: true, data: refData(data.standards.p97), lineStyle: { width: 1.5, type: 'dashed' } },
                        { name: '儿童实测', type: 'line', smooth: false, symbol: 'circle', symbolSize: 8, data: data.points.map(p => [Number(p.ageMonth), Number(p.value)]), lineStyle: { width: 2 }, itemStyle: { color: '#3A7BD5' } }
                    ]
                }, true);
            },
            levelClass(level) { return level === 'LOW' ? 'low' : level === 'HIGH' ? 'high' : 'normal'; },
            openRecord() { this.recordForm = { measureDate: App.todayStr(), heightCm: this.data && this.data.child.heightCm ? this.data.child.heightCm : '', weightKg: this.data && this.data.child.weightKg ? this.data.child.weightKg : '', headCm: '' }; this.showRecord = true; },
            numOrNull(v) { if (v === '' || v === null || v === undefined) return null; const n = Number(v); return isNaN(n) ? null : n; },
            async saveRecord() {
                if (!this.selectedChildId) return;
                const body = { measureDate: this.recordForm.measureDate, heightCm: this.numOrNull(this.recordForm.heightCm), weightKg: this.numOrNull(this.recordForm.weightKg), headCm: this.numOrNull(this.recordForm.headCm) };
                if (body.heightCm === null && body.weightKg === null && body.headCm === null) { App.toast('身高、体重、头围至少填写一项', 'error'); return; }
                this.saving = true;
                try {
                    await App.api('/growth/children/' + this.selectedChildId + '/records', { method: 'POST', body });
                    App.toast('生长测量已保存');
                    this.showRecord = false;
                    this.children = await App.api('/children');
                    await this.loadCurve();
                } catch (e) { App.toast(e.message, 'error'); }
                finally { this.saving = false; }
            },
            async withdrawLatest() {
                if (!this.selectedChildId || !this.latestRecord) return;
                if (!window.confirm('确认撤回 ' + this.latestRecord.measureDate
                        + ' 的最近一次生长测量吗？撤回后曲线和档案最近身高体重会回退到上一条记录。')) return;
                try {
                    await App.api('/growth/children/' + this.selectedChildId + '/records/withdraw-latest', { method: 'POST' });
                    App.toast('已撤回最近一次生长测量');
                    this.children = await App.api('/children');
                    await this.loadCurve();
                } catch (e) { App.toast(e.message, 'error'); }
            }
        },
        template: `
        <div class="page-wrap staff-growth-page">
            <div class="page-head">
                <div><h2>生长发育</h2><p class="muted">按性别与月龄匹配参考标准，计算 Z 评分并识别偏离</p></div>
                <div class="head-actions">
                    <button v-if="latestRecord" class="btn ghost" @click="withdrawLatest">撤回最近一次</button>
                    <button class="btn primary" @click="openRecord">＋ 录入测量</button>
                </div>
            </div>
            <div v-if="loading && !data" class="loading-box">正在加载生长数据…</div>
            <div v-else-if="error" class="empty-box"><p>{{ error }}</p><button class="btn ghost small" @click="loadChildren">重新加载</button></div>
            <template v-else>
                <div class="growth-controls staff">
                    <select class="select" :value="selectedChildId" @change="selectChild($event.target.value)">
                        <option v-for="c in children" :key="c.id" :value="c.id">{{ c.name }} · {{ c.sexLabel }} · {{ c.ageText }}</option>
                    </select>
                    <div class="indicator-tabs">
                        <button v-for="i in indicators" :key="i.key" class="indicator-tab" :class="{ selected: indicator === i.key }" @click="selectIndicator(i.key)">{{ i.label }}</button>
                    </div>
                </div>
                <div v-if="data" class="chart-card">
                    <div class="chart-title"><span>{{ data.child.name }} · {{ indicatorLabel }}生长曲线</span><em>{{ data.unit }}</em></div>
                    <div ref="chart" class="growth-chart large"></div>
                </div>
                <div v-if="data && latest" class="eval-card" :class="levelClass(latest.level)">
                    <div class="eval-head"><strong>最新评估</strong><span class="eval-level">{{ latest.levelLabel }}</span></div>
                    <div class="eval-metrics">
                        <div><span>测量值</span><b>{{ latest.value }}{{ latest.unit }}</b></div>
                        <div><span>Z 评分</span><b>{{ latest.z }}</b></div>
                        <div><span>百分位</span><b>{{ latest.percentile }}</b></div>
                    </div>
                    <div v-if="latest.deviations && latest.deviations.length" class="deviation-list">
                        <div v-for="d in latest.deviations" :key="d.type" class="deviation-item"><b>{{ d.label }}</b><span>{{ d.basis }}</span><em>{{ d.suggestion }}</em></div>
                    </div>
                    <p v-else class="hint">当前指标处于正常参考范围。</p>
                </div>
                <div v-if="data && !latest" class="empty-box small"><p>暂无测量记录</p></div>
                <div class="card" v-if="data && records.length">
                    <div class="card-head"><h3>测量记录</h3></div>
                    <div class="table-wrap">
                        <table class="table">
                            <thead><tr><th>测量日期</th><th>月龄</th><th>测量值</th><th>Z 评分</th><th>百分位</th><th>评估</th></tr></thead>
                            <tbody>
                            <tr v-for="p in records" :key="p.id">
                                <td>{{ p.measureDate }}</td>
                                <td>{{ p.ageMonth }} 月</td>
                                <td>{{ p.value }}{{ data.unit }}</td>
                                <td>{{ p.z }}</td>
                                <td>{{ p.percentile }}</td>
                                <td><span v-if="p.evaluation" class="eval-dot" :class="levelClass(p.evaluation.level)">{{ p.evaluation.levelLabel }}</span></td>
                            </tr>
                            </tbody>
                        </table>
                    </div>
                </div>
            </template>
            <div v-if="showRecord" class="modal-mask" @click.self="showRecord = false">
                <div class="modal-card small-card">
                    <div class="modal-head"><h3>录入生长测量</h3><button class="icon-btn small" @click="showRecord = false">×</button></div>
                    <div class="modal-body">
                        <div class="form-grid two">
                            <label class="form-field"><span>测量日期</span><input v-model="recordForm.measureDate" type="date"></label>
                            <label class="form-field"><span>身高（cm）</span><input v-model="recordForm.heightCm" type="number" step="0.1"></label>
                            <label class="form-field"><span>体重（kg）</span><input v-model="recordForm.weightKg" type="number" step="0.01"></label>
                            <label class="form-field"><span>头围（cm）</span><input v-model="recordForm.headCm" type="number" step="0.1"></label>
                        </div>
                        <p class="hint">保存后立即计算 Z 评分与百分位，并自动识别偏离。</p>
                    </div>
                    <div class="modal-foot"><button class="btn ghost" @click="showRecord = false">取消</button><button class="btn primary" :disabled="saving" @click="saveRecord">{{ saving ? '保存中…' : '保存测量' }}</button></div>
                </div>
            </div>
        </div>
        `
    };
})();
