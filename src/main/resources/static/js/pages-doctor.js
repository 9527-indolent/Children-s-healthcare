(function () {
    window.PageComponents = window.PageComponents || {};
    const C = window.PageComponents;

    C.DoctorWorkbench = {
        data() { return { workbench: null, loading: true, error: '', startingId: null }; },
        computed: {
            appointments() { return this.workbench ? this.workbench.appointments : []; },
            counts() { return this.workbench ? this.workbench.counts : { pending: 0, signed: 0, inProgress: 0, done: 0 }; },
            allergyAlerts() {
                const list = [];
                this.appointments.forEach(a => {
                    if (a.status === 4) return;
                    (a.allergies || []).forEach(al => list.push(Object.assign({ childName: a.childName, appointmentId: a.appointmentId }, al)));
                });
                return list;
            }
        },
        mounted() {
            this.load();
            this._visibilityHandler = () => { if (!document.hidden) this.load(); };
            document.addEventListener('visibilitychange', this._visibilityHandler);
            window.addEventListener('focus', this._visibilityHandler);
            this._refreshTimer = setInterval(() => { if (!document.hidden) this.load(); }, 15000);
        },
        beforeUnmount() {
            document.removeEventListener('visibilitychange', this._visibilityHandler);
            window.removeEventListener('focus', this._visibilityHandler);
            if (this._refreshTimer) clearInterval(this._refreshTimer);
        },
        methods: {
            async load() {
                this.loading = true; this.error = '';
                try { this.workbench = await App.api('/doctor/workbench'); }
                catch (e) { this.error = e.message; }
                finally { this.loading = false; }
            },
            async start(appt) {
                if (appt.visitId && appt.status === 3) {
                    this.$router.push('/doctor/consult/' + appt.visitId); return;
                }
                if (appt.status !== 2) return;
                this.startingId = appt.appointmentId;
                try {
                    const result = await App.api('/consultations/start', { method: 'POST', body: { appointmentId: appt.appointmentId } });
                    this.$router.push('/doctor/consult/' + result.visitId);
                } catch (e) { App.toast(e.message, 'error'); }
                finally { this.startingId = null; }
            },
            openArchive(appt) {
                this.$router.push({ path: '/archives', query: { keyword: appt.childName } });
            }
        },
        template: `
        <div class="page-wrap doctor-workbench">
            <div class="page-head">
                <div><h2>医生工作台</h2><p class="muted">{{ workbench ? workbench.date : '' }} · 今日接诊队列</p></div>
                <div class="head-actions"><button class="btn ghost" @click="load">刷新</button><button class="btn primary" @click="$router.push('/archives')">儿童档案</button></div>
            </div>
            <div v-if="loading && !workbench" class="loading-box">正在加载今日接诊队列…</div>
            <div v-else-if="error" class="empty-box"><p>{{ error }}</p><button class="btn ghost small" @click="load">重新加载</button></div>
            <template v-else>
                <div class="stat-grid">
                    <div class="stat-card"><span>待就诊</span><b>{{ counts.pending }}</b><em>等待护士签到</em></div>
                    <div class="stat-card"><span>已签到</span><b>{{ counts.signed }}</b><em>等待开始接诊</em></div>
                    <div class="stat-card"><span>就诊中</span><b>{{ counts.inProgress }}</b><em>继续编辑处方</em></div>
                    <div class="stat-card"><span>已完成</span><b>{{ counts.done }}</b><em>今日完成</em></div>
                </div>
                <div v-if="allergyAlerts.length" class="allergy-banner workbench-allergy-banner">
                    <span class="allergy-banner-label">过敏提醒</span>
                    <span v-for="al in allergyAlerts" :key="al.appointmentId + al.allergen" class="allergy-tag" :class="al.severity === 2 ? 'danger' : 'warn'">{{ al.childName }} · {{ al.allergen }}</span>
                </div>
                <div class="card">
                    <div class="card-head"><h3>今日患者</h3><span class="muted small">共 {{ appointments.length }} 人</span></div>
                    <div v-if="!appointments.length" class="empty-box"><p>今日暂无预约患者</p></div>
                    <div v-else class="table-wrap">
                        <table class="table">
                            <thead><tr><th>时段</th><th>排队</th><th>儿童 / 过敏史</th><th>分诊</th><th>状态</th><th>操作</th></tr></thead>
                            <tbody>
                            <tr v-for="a in appointments" :key="a.appointmentId">
                                <td>{{ a.period }}</td>
                                <td>
                                    <template v-if="a.queueNo"><b>No.{{ a.queueNo }}</b></template>
                                    <span v-else class="muted small">—</span>
                                </td>
                                <td>
                                    <strong>{{ a.childName }}</strong><span class="muted small cell-sub">{{ a.sexLabel }} · {{ a.ageText }} · {{ a.weightKg }}kg</span>
                                    <div v-if="a.allergies && a.allergies.length" class="cell-allergy-line">
                                        <span v-for="al in a.allergies" :key="al.allergen" class="allergy-tag mini" :class="al.severity === 2 ? 'danger' : 'warn'">{{ al.allergen }}</span>
                                    </div>
                                    <div v-else class="muted small cell-allergy-line">过敏史：无</div>
                                </td>
                                <td>{{ a.triageLabel }}</td>
                                <td><span class="status-badge" :class="'apt-' + a.status">{{ a.statusLabel }}</span></td>
                                <td class="actions">
                                    <button v-if="a.status === 2" class="btn primary small" :disabled="startingId === a.appointmentId" @click="start(a)">{{ startingId === a.appointmentId ? '进入中…' : '开始接诊' }}</button>
                                    <button v-else-if="a.status === 3" class="btn primary small" @click="start(a)">继续接诊</button>
                                    <button v-else-if="a.status === 1" class="btn ghost small" disabled>待签到</button>
                                    <button class="btn ghost small" @click="openArchive(a)">档案</button>
                                </td>
                            </tr>
                            </tbody>
                        </table>
                    </div>
                </div>
                <p class="hint">开始接诊后，儿童过敏史与既往史会常驻接诊工作区顶部，处方提交前自动执行用药安全校验。</p>
            </template>
        </div>
        `
    };

    C.Consult = {
        data() {
            return {
                visitId: null, detail: null, drugs: [], items: [],
                form: { drugCode: '', singleDose: '', freqPerDay: 3, days: 3 },
                checkResult: null, checking: false, submitting: false, completing: false, savingDiag: false,
                overrideReason: '', chiefComplaint: '', diagnosis: '',
                loading: true, error: '', showCompleteConfirm: false
            };
        },
        computed: {
            visit() { return this.detail ? this.detail.visit : {}; },
            child() { return this.detail ? this.detail.child : null; },
            prescriptions() { return this.detail ? this.detail.prescriptions : []; },
            canEdit() { return this.detail && this.visit.status === 0; },
            selectedDrug() { return this.drugs.find(d => d.code === this.form.drugCode) || null; },
            drugsMap() { const map = {}; this.drugs.forEach(d => map[d.code] = d); return map; }
        },
        watch: {
            '$route.params.visitId'(val) { this.visitId = val; this.load(); }
        },
        mounted() { this.load(); },
        methods: {
            async load() {
                this.visitId = this.$route.params.visitId;
                this.loading = true; this.error = ''; this.checkResult = null; this.items = [];
                try {
                    const result = await Promise.all([App.api('/visits/' + this.visitId), App.api('/drugs')]);
                    this.detail = result[0]; this.drugs = result[1];
                    this.chiefComplaint = this.visit.chiefComplaint || '';
                    this.diagnosis = this.visit.diagnosis || '';
                    if (!this.form.drugCode && this.drugs.length) this.form.drugCode = this.drugs[0].code;
                } catch (e) { this.error = e.message; }
                finally { this.loading = false; }
            },
            async refreshDetail() {
                try {
                    this.detail = await App.api('/visits/' + this.visitId);
                    this.chiefComplaint = this.visit.chiefComplaint || '';
                    this.diagnosis = this.visit.diagnosis || '';
                } catch (e) { App.toast(e.message, 'error'); }
            },
            async refreshPatientInfo() {
                try {
                    this.detail = await App.api('/visits/' + this.visitId);
                    App.toast('患者信息已刷新');
                } catch (e) { App.toast(e.message, 'error'); }
            },
            addItem() {
                if (!this.selectedDrug) { App.toast('请选择药品', 'error'); return; }
                const dose = Number(this.form.singleDose);
                if (!dose || dose <= 0) { App.toast('请输入大于 0 的单次剂量', 'error'); return; }
                this.items.push({
                    drugCode: this.selectedDrug.code, drugName: this.selectedDrug.name, spec: this.selectedDrug.spec,
                    singleDose: dose, doseUnit: this.selectedDrug.unit, freqPerDay: Number(this.form.freqPerDay),
                    days: Number(this.form.days), route: this.selectedDrug.route
                });
                this.form.singleDose = '';
                this.checkResult = null;
            },
            addQuick(code, dose, freq, days) {
                const drug = this.drugs.find(d => d.code === code);
                if (!drug) { App.toast('演示药品不存在', 'error'); return; }
                this.items.push({
                    drugCode: drug.code, drugName: drug.name, spec: drug.spec, singleDose: dose,
                    doseUnit: drug.unit, freqPerDay: freq, days: days, route: drug.route
                });
                this.checkResult = null;
                this.overrideReason = '';
            },
            quickIbuprofenSoft() { this.addQuick('IBU', 150, 3, 3); },
            quickAmoxicillinBlock() { this.addQuick('AMOX', 250, 3, 3); },
            quickIbuprofenHard() { this.addQuick('IBU', 200, 3, 3); },
            removeItem(index) { this.items.splice(index, 1); this.checkResult = null; },
            payloadItems() {
                return this.items.map(i => ({ drugCode: i.drugCode, singleDose: i.singleDose, doseUnit: i.doseUnit, freqPerDay: i.freqPerDay, days: i.days, route: i.route }));
            },
            async check() {
                if (!this.items.length) { App.toast('请先添加处方药品', 'error'); return; }
                this.checking = true;
                try {
                    this.checkResult = await App.api('/prescriptions/check', { method: 'POST', body: { childId: this.child.id, items: this.payloadItems() } });
                    await this.$nextTick();
                    if (this.$refs.checkPanel) this.$refs.checkPanel.scrollIntoView({ behavior: 'smooth', block: 'nearest' });
                } catch (e) { App.toast(e.message, 'error'); }
                finally { this.checking = false; }
            },
            async saveDiagnosis(silent) {
                if (!this.canEdit) return false;
                this.savingDiag = true;
                try {
                    await App.api('/visits/' + this.visitId, { method: 'PUT', body: { chiefComplaint: this.chiefComplaint, diagnosis: this.diagnosis } });
                    if (this.detail) { this.detail.visit.chiefComplaint = this.chiefComplaint; this.detail.visit.diagnosis = this.diagnosis; }
                    if (!silent) App.toast('诊断已保存');
                    return true;
                } catch (e) { App.toast(e.message, 'error'); return false; }
                finally { this.savingDiag = false; }
            },
            async submit() {
                if (!this.checkResult) { App.toast('请先校验处方', 'error'); return; }
                if (this.checkResult.level === 2) { App.toast('存在硬拦截规则，不能提交处方', 'error'); return; }
                if (this.checkResult.level === 1 && !this.overrideReason.trim()) { App.toast('请填写继续用药的理由', 'error'); return; }
                this.submitting = true;
                try {
                    const saved = await App.api('/prescriptions/submit', { method: 'POST', body: { visitId: this.visitId, items: this.payloadItems(), overrideReason: this.overrideReason } });
                    App.toast('处方已提交' + (saved.levelCode === 'WARN' ? '（已记录理由）' : ''));
                    this.items = []; this.checkResult = null; this.overrideReason = '';
                    this.form.singleDose = '';
                    await this.refreshDetail();
                } catch (e) { App.toast(e.message, 'error'); }
                finally { this.submitting = false; }
            },
            openComplete() { this.showCompleteConfirm = true; },
            async doComplete() {
                this.completing = true;
                try {
                    const ok = await this.saveDiagnosis(true);
                    if (!ok) return;
                    await App.api('/visits/' + this.visitId + '/complete', { method: 'POST' });
                    App.toast('接诊已完成');
                    this.showCompleteConfirm = false;
                    this.$router.push('/doctor/workbench');
                } catch (e) { App.toast(e.message, 'error'); }
                finally { this.completing = false; }
            },
            levelClass(level) { return level === 2 ? 'block' : level === 1 ? 'warn' : 'pass'; }
        },
        template: `
        <div class="page-wrap consult-page">
            <div class="page-head">
                <div><h2>接诊工作区</h2><p class="muted">过敏史与既往就诊常驻决策现场，处方提交前自动校验</p></div>
                <div class="head-actions">
                    <button class="btn ghost" @click="refreshPatientInfo">刷新患者信息</button>
                    <button class="btn ghost" @click="$router.push('/doctor/workbench')">返回工作台</button>
                    <button v-if="canEdit" class="btn primary" :disabled="completing" @click="openComplete">完成接诊</button>
                </div>
            </div>
            <div v-if="loading && !detail" class="loading-box">正在加载接诊信息…</div>
            <div v-else-if="error" class="empty-box"><p>{{ error }}</p><button class="btn ghost small" @click="load">重新加载</button></div>
            <template v-else-if="child">
                <div class="child-banner">
                    <div class="child-avatar" :class="child.sex === 'F' ? 'girl' : 'boy'">{{ child.name.slice(0, 1) }}</div>
                    <div class="child-banner-main">
                        <div class="child-name-line"><strong>{{ child.name }}</strong><span class="pill">{{ child.sexLabel }} · {{ child.ageText }}</span><span class="pill light">档案号 {{ child.archiveNo }}</span></div>
                        <div class="muted small">体重 {{ child.weightKg || '—' }} kg　身高 {{ child.heightCm || '—' }} cm　监护人 {{ child.guardianName || '—' }} {{ child.guardianPhone || '' }}</div>
                    </div>
                    <div class="banner-status">
                        <span v-if="child.birthWeek && child.birthWeek < 37" class="pill warn-pill">早产儿 {{ child.birthWeek }} 周 · 矫正月龄 {{ child.effectiveAgeMonths }} 月</span>
                        <span class="status-badge" :class="visit.status === 0 ? 'apt-3' : 'apt-4'">{{ visit.statusLabel }}</span>
                    </div>
                </div>
                <div class="allergy-banner" :class="{ danger: child.allergies && child.allergies.some(a => a.severity === 2) }">
                    <span class="allergy-banner-label">过敏史</span>
                    <template v-if="child.allergies && child.allergies.length">
                        <span v-for="a in child.allergies" :key="a.allergen" class="allergy-tag" :class="a.severity === 2 ? 'danger' : 'warn'">{{ a.allergen }} · {{ a.severityLabel }}</span>
                    </template>
                    <span v-else class="muted small">无已知过敏史</span>
                </div>
                <div class="consult-grid">
                    <div class="consult-left">
                        <div class="card">
                            <div class="card-head"><h3>病情记录</h3><span class="muted small">{{ visit.visitTime }}</span></div>
                            <label class="form-field"><span>主诉 / 现病史</span><textarea v-model="chiefComplaint" rows="2" :disabled="!canEdit" placeholder="描述本次就诊的主要症状与持续时间"></textarea></label>
                            <label class="form-field"><span>诊断</span><input v-model="diagnosis" :disabled="!canEdit" placeholder="填写临床诊断"></label>
                            <div class="form-actions"><button class="btn ghost" :disabled="!canEdit || savingDiag" @click="saveDiagnosis(false)">{{ savingDiag ? '保存中…' : '保存诊断' }}</button></div>
                        </div>
                        <div class="card">
                            <div class="card-head"><h3>过敏史与既往史</h3></div>
                            <div v-if="child.medicalHistory && child.medicalHistory.length">
                                <div v-for="(h, i) in child.medicalHistory" :key="i" class="history-line"><b>{{ h.disease }}</b><span>{{ h.diagDate || '' }} {{ h.note || '' }}</span></div>
                            </div>
                            <div v-else class="muted small">暂无既往病史记录</div>
                        </div>
                        <div class="card">
                            <div class="card-head"><h3>既往就诊</h3></div>
                            <div v-if="child.previousVisits && child.previousVisits.length">
                                <div v-for="v in child.previousVisits" :key="v.id" class="visit-line">
                                    <div class="visit-date">{{ v.visitTime }}</div>
                                    <div><b>{{ v.diagnosis || '未填写诊断' }}</b><span class="muted small">{{ v.chiefComplaint || '' }} · {{ v.doctorName }}</span></div>
                                </div>
                            </div>
                            <div v-else class="muted small">暂无既往就诊记录</div>
                        </div>
                    </div>
                    <div class="consult-right">
                        <div class="card" v-if="canEdit">
                            <div class="card-head"><h3>处方开单</h3><span class="muted small">提交前将自动进行用药安全校验</span></div>
                            <div class="drug-form">
                                <label class="form-field grow"><span>药品</span><select v-model="form.drugCode" class="select"><option v-for="d in drugs" :key="d.code" :value="d.code">{{ d.name }}（{{ d.spec }}）</option></select></label>
                                <label class="form-field dose-field"><span>单次剂量（{{ selectedDrug ? selectedDrug.unit : '单位' }}）</span><input v-model="form.singleDose" type="number" step="0.01" placeholder="如 100"></label>
                                <label class="form-field freq-field"><span>每日次数</span><select v-model="form.freqPerDay" class="select"><option :value="1">1 次</option><option :value="2">2 次</option><option :value="3">3 次</option><option :value="4">4 次</option></select></label>
                                <label class="form-field days-field"><span>天数</span><input v-model="form.days" type="number" min="1" max="30"></label>
                                <button class="btn primary add-drug-btn" type="button" @click="addItem">添加药品</button>
                            </div>
                            <div class="quick-demo">
                                <span>演示处方：</span>
                                <button type="button" class="quick-btn warn-btn" @click="quickIbuprofenSoft">布洛芬 150mg×3/日（软提示）</button>
                                <button type="button" class="quick-btn danger-btn" @click="quickAmoxicillinBlock">阿莫西林 250mg×3/日（过敏硬拦截）</button>
                                <button type="button" class="quick-btn danger-btn" @click="quickIbuprofenHard">布洛芬 200mg×3/日（剂量硬拦截）</button>
                            </div>
                            <div v-if="items.length" class="table-wrap item-table-wrap">
                                <table class="table items-table">
                                    <thead><tr><th>药品</th><th>单次剂量</th><th>频次</th><th>天数</th><th>用法</th><th></th></tr></thead>
                                    <tbody>
                                    <tr v-for="(it, idx) in items" :key="idx">
                                        <td><strong>{{ it.drugName }}</strong><span class="muted small cell-sub">{{ it.spec }}</span></td>
                                        <td>{{ it.singleDose }} {{ it.doseUnit }}</td>
                                        <td>每日 {{ it.freqPerDay }} 次</td>
                                        <td>{{ it.days }} 天</td>
                                        <td>{{ it.route }}</td>
                                        <td><button class="btn text small danger-text" type="button" @click="removeItem(idx)">移除</button></td>
                                    </tr>
                                    </tbody>
                                </table>
                            </div>
                            <div v-else class="empty-box small"><p>尚未添加药品</p></div>
                            <div class="form-actions">
                                <button class="btn primary" :disabled="checking || !items.length" @click="check">{{ checking ? '校验中…' : '校验处方' }}</button>
                            </div>
                            <div v-if="checkResult" ref="checkPanel" class="check-panel" :class="levelClass(checkResult.level)">
                                <div class="check-head">
                                    <div><span class="check-level">{{ checkResult.levelLabel }}</span><strong>{{ checkResult.message }}</strong></div>
                                    <span class="muted small">规则版本 {{ checkResult.ruleVersion }}</span>
                                </div>
                                <div v-if="checkResult.rules && checkResult.rules.length" class="rule-list">
                                    <div v-for="(r, idx) in checkResult.rules" :key="idx" class="rule-item" :class="r.level === 2 ? 'block' : 'warn'">
                                        <div class="rule-title"><span class="rule-badge">{{ r.levelLabel }}</span><b>{{ r.title }}</b><em v-if="r.drugName">{{ r.drugName }}</em></div>
                                        <p>{{ r.detail }}</p>
                                        <p class="rule-suggest">建议：{{ r.suggestion }}</p>
                                    </div>
                                </div>
                                <div v-if="checkResult.level === 1" class="override-box">
                                    <label class="form-field"><span>继续用药理由（必填，将写入审计日志）</span><textarea v-model="overrideReason" rows="2" placeholder="例如：家长既往使用无不适，知情同意后继续"></textarea></label>
                                </div>
                                <div v-if="checkResult.level === 2" class="block-note">存在硬拦截规则，处方不能提交。请调整剂量或更换药品后重新校验。</div>
                                <div class="check-actions">
                                    <button v-if="checkResult.level <= 1" class="btn primary" :disabled="submitting || (checkResult.level === 1 && !overrideReason.trim())" @click="submit">{{ submitting ? '提交中…' : '提交处方' }}</button>
                                    <button class="btn ghost" @click="checkResult = null">收起结果</button>
                                </div>
                            </div>
                        </div>
                        <div v-else class="completed-banner">本次就诊已完成，处方不可再修改。</div>
                        <div v-if="prescriptions.length" class="card">
                            <div class="card-head"><h3>已提交处方</h3><span class="muted small">{{ prescriptions.length }} 张</span></div>
                            <div v-for="p in prescriptions" :key="p.id" class="saved-presc">
                                <div class="saved-presc-head"><span class="status-badge" :class="'presc-' + p.checkLevel">{{ p.levelLabel }}</span><span class="muted small">{{ p.createdAt }}</span></div>
                                <div v-for="it in p.items" :key="it.drugCode" class="saved-drug"><strong>{{ it.drugName }}</strong><span>{{ it.singleDose }}{{ it.doseUnit }} · 每日 {{ it.freqPerDay }} 次 · {{ it.days }} 天</span></div>
                                <div v-if="p.overrideReason" class="override-text">放行理由：{{ p.overrideReason }}</div>
                            </div>
                        </div>
                        <div v-else-if="!canEdit" class="empty-box small"><p>本次就诊未开具处方</p></div>
                    </div>
                </div>
            </template>
            <div v-if="showCompleteConfirm" class="modal-mask" @click.self="showCompleteConfirm = false">
                <div class="modal-card small-card">
                    <div class="modal-head"><h3>完成接诊</h3><button class="icon-btn small" @click="showCompleteConfirm = false">×</button></div>
                    <div class="modal-body"><p>确认完成对 <b>{{ child ? child.name : '' }}</b> 的本次接诊？完成后预约将结束，处方不可再修改。</p></div>
                    <div class="modal-foot"><button class="btn ghost" @click="showCompleteConfirm = false">返回</button><button class="btn primary" :disabled="completing" @click="doComplete">{{ completing ? '完成中…' : '确认完成' }}</button></div>
                </div>
            </div>
        </div>
        `
    };
})();
