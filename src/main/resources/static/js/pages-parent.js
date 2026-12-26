(function () {
    window.PageComponents = window.PageComponents || {};
    const C = window.PageComponents;

    C.ParentHome = {
        data() {
            return {
                home: null, loading: true, error: '', showBind: false,
                bindArchiveNo: '', bindPhoneLast4: '', binding: false, icons: App.iconPaths
            };
        },
        computed: {
            user() { return App.store.user || {}; },
            children() { return this.home ? this.home.children : []; },
            appointments() { return this.home ? this.home.appointments : []; },
            todayText() { const t = App.todayStr(); return App.prettyDate(t) + ' ' + App.weekLabel(t); }
        },
        mounted() { this.load(); },
        methods: {
            async load() {
                this.loading = true; this.error = '';
                try { this.home = await App.api('/parent/home'); }
                catch (e) { this.error = e.message; }
                finally { this.loading = false; }
            },
            go(path) { this.$router.push(path); },
            shortDate(s) { return App.shortDate(s); },
            weekLabel(s) { return App.weekLabel(s); },
            async bindChild() {
                if (!this.bindArchiveNo || !this.bindPhoneLast4) {
                    App.toast('请填写档案号和手机号后四位', 'error'); return;
                }
                this.binding = true;
                try {
                    this.home = await App.api('/parent/binding', {
                        method: 'POST', body: { archiveNo: this.bindArchiveNo.trim(), phoneLast4: this.bindPhoneLast4.trim() }
                    });
                    this.showBind = false; this.bindArchiveNo = ''; this.bindPhoneLast4 = '';
                    App.toast('儿童档案绑定成功');
                } catch (e) { App.toast(e.message, 'error'); }
                finally { this.binding = false; }
            }
        },
        template: `
        <div class="parent-page">
            <div class="phone-hero">
                <div>
                    <p class="eyebrow">{{ todayText }}</p>
                    <h2>你好，{{ user.realName }}</h2>
                    <p class="muted">今天也要照顾好孩子</p>
                </div>
                <button class="icon-btn" title="绑定儿童" @click="showBind = true">+</button>
            </div>
            <div v-if="loading" class="loading-box">正在加载孩子档案…</div>
            <div v-else-if="error" class="empty-box">
                <p>{{ error }}</p><button class="btn ghost small" @click="load">重新加载</button>
            </div>
            <template v-else>
                <div v-if="!children.length" class="empty-box">
                    <p>还没有绑定儿童档案</p>
                    <button class="btn primary small" @click="showBind = true">绑定儿童</button>
                </div>
                <template v-else>
                    <div v-for="child in children" :key="child.id" class="child-card">
                        <div class="child-card-top">
                            <div class="child-avatar" :class="child.sex === 'F' ? 'girl' : 'boy'">{{ child.name.slice(0, 1) }}</div>
                            <div class="child-main">
                                <div class="child-name-line"><strong>{{ child.name }}</strong><span class="pill">{{ child.sexLabel }} · {{ child.ageText }}</span></div>
                                <div class="muted small">档案号 {{ child.archiveNo }}</div>
                            </div>
                            <span class="archive-badge" :class="'archive-' + child.status">{{ child.statusLabel }}</span>
                        </div>
                        <div class="allergy-line">
                            <span class="allergy-label">过敏史</span>
                            <template v-if="child.allergies.length">
                                <span v-for="a in child.allergies" :key="a.allergen" class="allergy-tag" :class="a.severity === 2 ? 'danger' : 'warn'">{{ a.allergen }} · {{ a.severityLabel }}</span>
                            </template>
                            <span v-else class="muted small">暂无已知过敏</span>
                        </div>
                        <div class="child-metrics">
                            <div><span>体重</span><b>{{ child.weightKg || '—' }}<em>kg</em></b></div>
                            <div><span>身高</span><b>{{ child.heightCm || '—' }}<em>cm</em></b></div>
                            <div><span>最近就诊</span><b class="metric-date">{{ child.lastVisit ? child.lastVisit.visitDate : '暂无' }}</b></div>
                        </div>
                        <div v-if="child.lastVisit" class="last-visit">最近诊断：{{ child.lastVisit.diagnosis || '—' }} <span>· {{ child.lastVisit.doctorName }}<template v-if="child.lastVisit.deptName">（{{ child.lastVisit.deptName }}）</template></span></div>
                        <div class="quick-grid">
                            <button class="quick-card quick-primary" @click="go('/parent/appointment')">
                                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M4 6h16v15H4zM4 10h16M8 3v5M16 3v5"/></svg><span>预约挂号</span>
                            </button>
                            <button class="quick-card" @click="go('/parent/records')">
                                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M6 3h8l4 4v14H6zM14 3v5h4M9 13h6M9 17h6"/></svg><span>就诊记录</span>
                            </button>
                            <button class="quick-card" @click="go('/parent/growth')">
                                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M4 20V10M10 20V4M16 20v-7M22 20H2"/></svg><span>生长曲线</span>
                            </button>
                            <button class="quick-card" @click="go('/parent/notices')">
                                <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.8"><path d="M12 3l8 3v6c0 5-3.5 8-8 9-4.5-1-8-4-8-9V6z"/><path d="M9 12l2 2 4-4"/></svg><span>用药提醒</span>
                            </button>
                        </div>
                    </div>
                </template>
                <div class="section-head"><h3>我的预约</h3><button class="btn text small" @click="go('/parent/appointment')">查看全部</button></div>
                <div v-if="!appointments.length" class="empty-box small"><p>暂无预约</p></div>
                <div v-for="a in appointments" :key="a.id" class="appt-row">
                    <div class="appt-date"><b>{{ shortDate(a.date) }}</b><span>{{ weekLabel(a.date) }}</span></div>
                    <div class="appt-body"><strong>{{ a.childName }} · {{ a.doctorName }}<template v-if="a.deptName">（{{ a.deptName }}）</template></strong><span class="muted">{{ a.period }} · {{ a.appointmentNo }}</span></div>
                    <span class="status-badge" :class="'apt-' + a.status">{{ a.statusLabel }}</span>
                </div>
            </template>
            <div class="parent-footer-note">演示数据仅用于课程展示，不作为真实医疗建议。</div>
            <div v-if="showBind" class="modal-mask" @click.self="showBind = false">
                <div class="modal-card">
                    <div class="modal-head"><h3>绑定儿童</h3><button class="icon-btn small" @click="showBind = false">×</button></div>
                    <div class="modal-body">
                        <label class="form-field"><span>儿童档案号</span><input v-model="bindArchiveNo" placeholder="例如 4401202306000001"></label>
                        <label class="form-field"><span>监护人手机号后四位</span><input v-model="bindPhoneLast4" maxlength="4" placeholder="例如 1234"></label>
                        <p class="hint">绑定后可查看该儿童的档案摘要、就诊记录与生长曲线。</p>
                    </div>
                    <div class="modal-foot"><button class="btn ghost" @click="showBind = false">取消</button><button class="btn primary" :disabled="binding" @click="bindChild">{{ binding ? '绑定中…' : '确认绑定' }}</button></div>
                </div>
            </div>
        </div>
        `
    };

    C.ParentAppointment = {
        data() {
            return {
                home: null, slots: [], loading: true, error: '', dates: [], selectedDate: '',
                selectedChildId: null, selectedSlot: null, showConfirm: false, booking: false,
                lastBooking: null, cancelTarget: null, cancelReason: '', canceling: false
            };
        },
        computed: {
            children() { return this.home ? this.home.children : []; },
            appointments() { return this.home ? this.home.appointments : []; },
            daySlots() { return this.slots.filter(s => s.date === this.selectedDate); },
            doctorGroups() {
                const groups = {};
                this.daySlots.forEach(s => {
                    if (!groups[s.doctorId]) groups[s.doctorId] = { doctorId: s.doctorId, doctorName: s.doctorName, deptName: s.deptName, slots: [] };
                    groups[s.doctorId].slots.push(s);
                });
                return Object.values(groups);
            },
            selectedChild() { return this.children.find(c => c.id === this.selectedChildId) || null; }
        },
        mounted() { this.loadData(); },
        methods: {
            shortDate(s) { return App.shortDate(s); },
            weekLabel(s) { return App.weekLabel(s); },
            async loadData() {
                this.loading = true; this.error = '';
                try {
                    const result = await Promise.all([App.api('/parent/home'), App.api('/slots?days=7')]);
                    this.home = result[0]; this.slots = result[1];
                    this.dates = this.buildDates();
                    if (!this.selectedDate || !this.dates.some(d => d.date === this.selectedDate)) {
                        this.selectedDate = App.todayStr();
                    }
                    if (!this.selectedChildId && this.children.length) this.selectedChildId = this.children[0].id;
                } catch (e) { this.error = e.message; }
                finally { this.loading = false; }
            },
            buildDates() {
                const list = [];
                for (let i = 0; i < 7; i++) {
                    const d = new Date(); d.setDate(d.getDate() + i);
                    const pad = n => String(n).padStart(2, '0');
                    const date = d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate());
                    list.push({ date, label: i === 0 ? '今天' : i === 1 ? '明天' : App.weekLabel(date), day: pad(d.getMonth() + 1) + '/' + pad(d.getDate()) });
                }
                return list;
            },
            chooseDate(date) { this.selectedDate = date; },
            chooseSlot(slot) {
                if (slot.remain <= 0) return;
                if (!this.children.length) { App.toast('请先绑定儿童档案', 'error'); return; }
                this.selectedSlot = slot; this.showConfirm = true;
            },
            async confirmBook() {
                if (!this.selectedSlot || !this.selectedChildId) return;
                this.booking = true;
                try {
                    this.lastBooking = await App.api('/appointments', {
                        method: 'POST', body: { childId: this.selectedChildId, slotId: this.selectedSlot.slotId }
                    });
                    this.showConfirm = false; this.selectedSlot = null;
                    App.toast('预约成功，预约号 ' + this.lastBooking.appointmentNo);
                    await this.loadData();
                } catch (e) { App.toast(e.message, 'error'); }
                finally { this.booking = false; }
            },
            openCancel(appt) { this.cancelTarget = appt; this.cancelReason = ''; },
            async doCancel() {
                if (!this.cancelTarget) return;
                this.canceling = true;
                try {
                    await App.api('/appointments/' + this.cancelTarget.id + '/cancel', { method: 'POST', body: { reason: this.cancelReason || '家长取消' } });
                    App.toast('预约已取消');
                    this.cancelTarget = null;
                    await this.loadData();
                } catch (e) { App.toast(e.message, 'error'); }
                finally { this.canceling = false; }
            }
        },
        template: `
        <div class="parent-page appointment-page">
            <div class="page-head compact">
                <div><h2>预约挂号</h2><p class="muted">选择日期与医生号源，预约后请按时到院签到</p></div>
            </div>
            <div v-if="lastBooking" class="success-banner">
                <strong>预约成功</strong>
                <span>{{ lastBooking.childName }} · {{ lastBooking.doctorName }}<template v-if="lastBooking.deptName">（{{ lastBooking.deptName }}）</template> · {{ lastBooking.date }} {{ lastBooking.period }}</span>
                <em>预约号 {{ lastBooking.appointmentNo }}</em>
            </div>
            <div v-if="loading" class="loading-box">正在加载号源…</div>
            <div v-else-if="error" class="empty-box"><p>{{ error }}</p><button class="btn ghost small" @click="loadData">重新加载</button></div>
            <template v-else>
                <div v-if="!children.length" class="empty-box"><p>请先绑定儿童档案后再预约</p></div>
                <template v-else>
                    <div class="child-switch" v-if="children.length > 1">
                        <button v-for="c in children" :key="c.id" class="child-chip" :class="{ selected: c.id === selectedChildId }" @click="selectedChildId = c.id">{{ c.name }} · {{ c.ageText }}</button>
                    </div>
                    <div class="date-tabs">
                        <button v-for="d in dates" :key="d.date" class="date-tab" :class="{ selected: d.date === selectedDate }" @click="chooseDate(d.date)">
                            <b>{{ d.day }}</b><span>{{ d.label }}</span>
                        </button>
                    </div>
                    <div v-if="!doctorGroups.length" class="empty-box small"><p>当天暂无可预约号源</p></div>
                    <div v-for="g in doctorGroups" :key="g.doctorId" class="doctor-card">
                        <div class="doctor-head">
                            <div class="doctor-avatar">{{ g.doctorName.slice(0, 1) }}</div>
                            <div><strong>{{ g.doctorName }}</strong><span class="muted small">{{ g.deptName || '科室未配置' }} · {{ selectedChild ? selectedChild.name : '' }}</span></div>
                        </div>
                        <div class="slot-grid">
                            <button v-for="s in g.slots" :key="s.slotId" class="slot-btn" :class="{ full: s.remain <= 0 }" :disabled="s.remain <= 0" @click="chooseSlot(s)">
                                <b>{{ s.period }}</b><span>{{ s.remain > 0 ? '余 ' + s.remain + ' 个' : '已约满' }}</span>
                            </button>
                        </div>
                    </div>
                    <div class="section-head"><h3>我的预约</h3></div>
                    <div v-if="!appointments.length" class="empty-box small"><p>暂无预约</p></div>
                    <div v-for="a in appointments" :key="a.id" class="appt-row">
                        <div class="appt-date"><b>{{ shortDate(a.date) }}</b><span>{{ weekLabel(a.date) }}</span></div>
                        <div class="appt-body"><strong>{{ a.childName }} · {{ a.doctorName }}<template v-if="a.deptName">（{{ a.deptName }}）</template></strong><span class="muted">{{ a.period }} · {{ a.appointmentNo }}</span></div>
                        <span class="status-badge" :class="'apt-' + a.status">{{ a.statusLabel }}</span>
                        <button v-if="a.status === 1" class="btn text small danger-text" @click="openCancel(a)">取消</button>
                    </div>
                </template>
            </template>
            <div v-if="showConfirm" class="modal-mask" @click.self="showConfirm = false">
                <div class="modal-card small-card">
                    <div class="modal-head"><h3>确认预约</h3><button class="icon-btn small" @click="showConfirm = false">×</button></div>
                    <div class="modal-body">
                        <div class="confirm-block"><span>就诊人</span><b>{{ selectedChild ? selectedChild.name : '—' }}</b></div>
                        <div class="confirm-block"><span>医生</span><b>{{ selectedSlot ? selectedSlot.doctorName + (selectedSlot.deptName ? '（' + selectedSlot.deptName + '）' : '') : '' }}</b></div>
                        <div class="confirm-block"><span>日期</span><b>{{ selectedSlot ? selectedSlot.date + ' ' + weekLabel(selectedSlot.date) : '' }}</b></div>
                        <div class="confirm-block"><span>时段</span><b>{{ selectedSlot ? selectedSlot.period : '' }}</b></div>
                        <p class="hint">预约成功后请在就诊前 15 分钟到院签到。</p>
                    </div>
                    <div class="modal-foot"><button class="btn ghost" @click="showConfirm = false">再看看</button><button class="btn primary" :disabled="booking" @click="confirmBook">{{ booking ? '提交中…' : '确认预约' }}</button></div>
                </div>
            </div>
            <div v-if="cancelTarget" class="modal-mask" @click.self="cancelTarget = null">
                <div class="modal-card small-card">
                    <div class="modal-head"><h3>取消预约</h3><button class="icon-btn small" @click="cancelTarget = null">×</button></div>
                    <div class="modal-body">
                        <p>将取消 {{ cancelTarget.childName }} 在 {{ cancelTarget.date }} {{ cancelTarget.period }} 的预约。</p>
                        <label class="form-field"><span>取消原因（可选）</span><input v-model="cancelReason" placeholder="例如：时间冲突"></label>
                    </div>
                    <div class="modal-foot"><button class="btn ghost" @click="cancelTarget = null">返回</button><button class="btn danger" :disabled="canceling" @click="doCancel">{{ canceling ? '取消中…' : '确认取消' }}</button></div>
                </div>
            </div>
        </div>
        `
    };

    C.ParentNotices = {
        data() {
            return { items: [], unread: 0, loading: true, error: '', readingAll: false };
        },
        mounted() { this.load(); },
        methods: {
            async load() {
                this.loading = true; this.error = '';
                try {
                    const data = await App.api('/parent/notices');
                    this.items = data.items || [];
                    this.unread = data.unread || 0;
                } catch (e) { this.error = e.message; }
                finally { this.loading = false; }
            },
            async markRead(item) {
                if (!item || item.isRead) return;
                try {
                    await App.api('/parent/notices/' + item.id + '/read', { method: 'POST' });
                    item.isRead = true;
                    this.unread = Math.max(0, this.unread - 1);
                } catch (e) { App.toast(e.message, 'error'); }
            },
            async readAll() {
                if (!this.unread || this.readingAll) return;
                this.readingAll = true;
                try {
                    await App.api('/parent/notices/read-all', { method: 'POST' });
                    this.items.forEach(item => item.isRead = true);
                    this.unread = 0;
                    App.toast('已全部标记为已读');
                } catch (e) { App.toast(e.message, 'error'); }
                finally { this.readingAll = false; }
            }
        },
        template: `
        <div class="parent-page">
            <div class="page-head compact">
                <div><h2>提醒</h2><p class="muted">预约、用药与复诊提醒<span v-if="unread">（{{ unread }} 条未读）</span></p></div>
                <button class="btn ghost small" :disabled="!unread || readingAll" @click="readAll">{{ readingAll ? '处理中…' : '全部已读' }}</button>
            </div>
            <div v-if="loading" class="loading-box">正在加载提醒…</div>
            <div v-else-if="error" class="empty-box"><p>{{ error }}</p><button class="btn ghost small" @click="load">重新加载</button></div>
            <div v-else-if="!items.length" class="empty-box"><p>暂无提醒</p></div>
            <template v-else>
                <div v-for="n in items" :key="n.id" class="notice-card" :class="{ unread: !n.isRead }">
                    <div class="notice-head">
                        <span class="notice-type">{{ n.typeLabel }}</span>
                        <span class="muted small">{{ n.createdAt }}</span>
                        <span v-if="!n.isRead" class="unread-dot"></span>
                    </div>
                    <div class="notice-title">{{ n.title }}</div>
                    <p class="notice-content">{{ n.content }}</p>
                    <div class="notice-foot">
                        <span v-if="n.childName" class="muted small">{{ n.childName }}</span>
                        <button v-if="!n.isRead" class="btn text small" @click="markRead(n)">标记已读</button>
                    </div>
                </div>
            </template>
        </div>
        `
    };

    C.ParentRecords = {
        data() {
            return { home: null, selectedChildId: null, visits: [], reports: [], loading: true, visitsLoading: false,
                reportsLoading: false, reportDetail: null, showReport: false, error: '' };
        },
        computed: {
            children() { return this.home ? this.home.children : []; },
            selectedChild() { return this.children.find(c => c.id === this.selectedChildId) || null; }
        },
        mounted() { this.load(); },
        methods: {
            async load() {
                this.loading = true; this.error = '';
                try {
                    this.home = await App.api('/parent/home');
                    if (this.children.length) {
                        this.selectedChildId = this.children[0].id;
                        await this.loadVisits();
                        await this.loadReports();
                    }
                } catch (e) { this.error = e.message; }
                finally { this.loading = false; }
            },
            async selectChild(id) {
                this.selectedChildId = Number(id);
                await Promise.all([this.loadVisits(), this.loadReports()]);
            },
            async loadVisits() {
                if (!this.selectedChildId) return;
                this.visitsLoading = true;
                try { this.visits = await App.api('/parent/children/' + this.selectedChildId + '/visits'); }
                catch (e) { App.toast(e.message, 'error'); this.visits = []; }
                finally { this.visitsLoading = false; }
            },
            async loadReports() {
                if (!this.selectedChildId) return;
                this.reportsLoading = true;
                try { this.reports = await App.api('/parent/children/' + this.selectedChildId + '/reports'); }
                catch (e) { App.toast(e.message, 'error'); this.reports = []; }
                finally { this.reportsLoading = false; }
            },
            openReport(report) {
                this.reportDetail = report;
                this.showReport = true;
            },
            go(path) { this.$router.push(path); }
        },
        template: `
        <div class="parent-page">
            <div class="page-head compact">
                <div><h2>就诊记录</h2><p class="muted">查看孩子的历次就诊、诊断、处方与检查报告</p></div>
                <button class="btn ghost small" @click="go('/parent/growth')">生长曲线</button>
            </div>
            <div v-if="loading" class="loading-box">正在加载…</div>
            <div v-else-if="error" class="empty-box"><p>{{ error }}</p><button class="btn ghost small" @click="load">重新加载</button></div>
            <template v-else>
                <div v-if="children.length > 1" class="child-switch">
                    <button v-for="c in children" :key="c.id" class="child-chip" :class="{ selected: c.id === selectedChildId }" @click="selectChild(c.id)">{{ c.name }} · {{ c.ageText }}</button>
                </div>
                <div v-if="!children.length" class="empty-box"><p>还没有绑定儿童档案</p></div>
                <div v-else-if="visitsLoading" class="loading-box">正在加载就诊记录…</div>
                <div v-else-if="!visits.length" class="empty-box"><p>暂无就诊记录</p></div>
                <div v-else>
                    <div v-for="visit in visits" :key="visit.id" class="record-card">
                        <div class="record-head">
                            <div class="record-date"><b>{{ visit.visitTime ? visit.visitTime.slice(0, 10) : '' }}</b><span>{{ visit.appointmentDate ? visit.appointmentDate + ' ' + visit.period : '门诊就诊' }}</span></div>
                            <span class="status-badge" :class="visit.status === 0 ? 'apt-3' : 'apt-4'">{{ visit.statusLabel }}</span>
                        </div>
                        <div class="record-row"><span>接诊医生</span><b>{{ visit.doctorName || '—' }}<template v-if="visit.deptName">（{{ visit.deptName }}）</template></b></div>
                        <div class="record-row"><span>主诉</span><b>{{ visit.chiefComplaint || '—' }}</b></div>
                        <div class="record-row"><span>诊断</span><b>{{ visit.diagnosis || '—' }}</b></div>
                        <div v-if="visit.prescriptions && visit.prescriptions.length" class="presc-list">
                            <div v-for="p in visit.prescriptions" :key="p.id" class="presc-card">
                                <div class="presc-title"><span>处方</span><em>{{ p.createdAt }}</em></div>
                                <div v-for="item in p.items" :key="item.drugName + item.singleDose" class="drug-item">
                                    <div><strong>{{ item.drugName }}</strong><span class="muted">{{ item.spec }}</span></div>
                                    <div class="drug-usage">每次 {{ item.singleDose }}{{ item.doseUnit }} · 每日 {{ item.freqPerDay }} 次 · 共 {{ item.days }} 天</div>
                                </div>
                            </div>
                        </div>
                        <div v-else class="muted small no-presc">本次就诊未开具处方</div>
                    </div>
                    <p class="parent-footer-note">请遵医嘱用药，如出现不适请及时就医。</p>
                </div>
                <div class="section-head"><h3>检查报告</h3></div>
                <div v-if="reportsLoading" class="loading-box">正在加载检查报告…</div>
                <div v-else-if="!reports.length" class="empty-box small"><p>暂无检查报告</p></div>
                <div v-else>
                    <div v-for="r in reports" :key="r.id" class="record-card report-card">
                        <div class="record-head">
                            <div class="record-date"><b>{{ r.reportDate }}</b><span>{{ r.reportTypeLabel }}</span></div>
                            <button class="btn text small" @click="openReport(r)">查看</button>
                        </div>
                        <div class="report-title">{{ r.title }}</div>
                        <div class="muted small">{{ r.summary }}</div>
                    </div>
                </div>
            </template>
            <div v-if="showReport && reportDetail" class="modal-mask" @click.self="showReport = false">
                <div class="modal-card">
                    <div class="modal-head"><h3>{{ reportDetail.title }}</h3><button class="icon-btn small" @click="showReport = false">×</button></div>
                    <div class="modal-body">
                        <div class="confirm-block"><span>报告类型</span><b>{{ reportDetail.reportTypeLabel }}</b></div>
                        <div class="confirm-block"><span>报告日期</span><b>{{ reportDetail.reportDate }}</b></div>
                        <div class="confirm-block"><span>报告编号</span><b class="mono">{{ reportDetail.reportNo }}</b></div>
                        <div class="report-block"><span>摘要</span><p>{{ reportDetail.summary || '—' }}</p></div>
                        <div class="report-block"><span>检查所见</span><p>{{ reportDetail.findings || '—' }}</p></div>
                        <div class="report-block"><span>结论</span><p>{{ reportDetail.conclusion || '—' }}</p></div>
                        <p class="hint">报告内容为课程演示合成数据，不作为临床诊断依据。</p>
                    </div>
                    <div class="modal-foot"><button class="btn ghost" @click="showReport = false">关闭</button></div>
                </div>
            </div>
        </div>
        `
    };

    C.ParentGrowth = {
        data() {
            return {
                home: null, children: [], selectedChildId: null, indicator: 'height',
                data: null, loading: true, error: '', indicators: [{ key: 'height', label: '身高' }, { key: 'weight', label: '体重' }, { key: 'head', label: '头围' }]
            };
        },
        computed: {
            child() { return this.data ? this.data.child : null; },
            latest() { return this.data ? this.data.latest : null; },
            records() { return this.data ? this.data.points.slice().reverse() : []; },
            indicatorLabel() { return this.indicators.find(i => i.key === this.indicator).label; }
        },
        mounted() {
            this._resizeHandler = () => { if (this._chart) this._chart.resize(); };
            window.addEventListener('resize', this._resizeHandler);
            this.load();
        },
        beforeUnmount() {
            window.removeEventListener('resize', this._resizeHandler);
            if (this._chart) { this._chart.dispose(); this._chart = null; }
        },
        methods: {
            async load() {
                this.loading = true; this.error = '';
                try {
                    this.home = await App.api('/parent/home');
                    this.children = this.home.children || [];
                    if (this.children.length) {
                        this.selectedChildId = this.children[0].id;
                        await this.loadCurve();
                    }
                } catch (e) { this.error = e.message; }
                finally { this.loading = false; }
            },
            async selectChild(id) {
                this.selectedChildId = Number(id);
                await this.loadCurve();
            },
            async selectIndicator(indicator) {
                if (this.indicator === indicator) return;
                this.indicator = indicator;
                await this.loadCurve();
            },
            async loadCurve() {
                if (!this.selectedChildId) return;
                this.loading = true;
                try {
                    this.data = await App.api('/growth/children/' + this.selectedChildId + '/curve?indicator=' + this.indicator);
                    await this.$nextTick();
                    this.renderChart();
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
                    legend: { data: ['P3', 'P50', 'P97', '孩子实测'], top: 0, textStyle: { color: '#646A73', fontSize: 11 } },
                    grid: { left: 44, right: 16, top: 36, bottom: 28 },
                    xAxis: { type: 'value', name: '月龄', min: 0, max: data.maxMonth, nameTextStyle: { color: '#9AA1AB' }, axisLabel: { color: '#8A919A' }, splitLine: { lineStyle: { color: '#F0F2F5' } } },
                    yAxis: { type: 'value', name: data.unit, scale: true, nameTextStyle: { color: '#9AA1AB' }, axisLabel: { color: '#8A919A' }, splitLine: { lineStyle: { color: '#F0F2F5' } } },
                    series: [
                        { name: 'P3', type: 'line', symbol: 'none', smooth: true, data: refData(data.standards.p3), lineStyle: { width: 1.5, type: 'dashed' } },
                        { name: 'P50', type: 'line', symbol: 'none', smooth: true, data: refData(data.standards.p50), lineStyle: { width: 2 } },
                        { name: 'P97', type: 'line', symbol: 'none', smooth: true, data: refData(data.standards.p97), lineStyle: { width: 1.5, type: 'dashed' } },
                        { name: '孩子实测', type: 'line', smooth: false, symbol: 'circle', symbolSize: 8, data: data.points.map(p => [Number(p.ageMonth), Number(p.value)]), lineStyle: { width: 2 }, itemStyle: { color: '#3A7BD5' } }
                    ]
                }, true);
            },
            levelClass(level) { return level === 'LOW' ? 'low' : level === 'HIGH' ? 'high' : 'normal'; },
            deviationLabel(type) {
                return { LOW: '偏低', HIGH: '偏高', TREND_DOWN: '增长不足', TREND_UP: '增长过快' }[type] || type;
            }
        },
        template: `
        <div class="parent-page">
            <div class="page-head compact">
                <div><h2>成长曲线</h2><p class="muted">参考标准为演示数据，仅用于课程展示</p></div>
            </div>
            <div v-if="loading && !data" class="loading-box">正在加载生长数据…</div>
            <div v-else-if="error" class="empty-box"><p>{{ error }}</p><button class="btn ghost small" @click="load">重新加载</button></div>
            <template v-else>
                <div v-if="!children.length" class="empty-box"><p>还没有绑定儿童档案</p></div>
                <template v-else>
                    <div class="growth-controls">
                        <select class="select" :value="selectedChildId" @change="selectChild($event.target.value)">
                            <option v-for="c in children" :key="c.id" :value="c.id">{{ c.name }} · {{ c.ageText }}</option>
                        </select>
                        <div class="indicator-tabs">
                            <button v-for="i in indicators" :key="i.key" class="indicator-tab" :class="{ selected: indicator === i.key }" @click="selectIndicator(i.key)">{{ i.label }}</button>
                        </div>
                    </div>
                    <div v-if="data" class="chart-card">
                        <div class="chart-title"><span>{{ data.child.name }} · {{ indicatorLabel }}生长曲线</span><em>{{ data.unit }}</em></div>
                        <div ref="chart" class="growth-chart"></div>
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
                    <div v-if="data && !latest" class="empty-box small"><p>暂无测量记录，录入后即可看到评估结果</p></div>
                    <div v-if="data && records.length" class="record-list">
                        <div class="section-head"><h3>测量记录</h3></div>
                        <div v-for="p in records" :key="p.id" class="growth-row">
                            <div><b>{{ p.measureDate }}</b><span class="muted">{{ p.ageMonth }} 月龄</span></div>
                            <div class="growth-value"><b>{{ p.value }}{{ data.unit }}</b><span v-if="p.evaluation" :class="'eval-dot ' + levelClass(p.evaluation.level)">{{ p.evaluation.levelLabel }}</span></div>
                            <div class="growth-z">Z {{ p.z }}<span>P{{ p.percentile }}</span></div>
                        </div>
                    </div>
                </template>
            </template>
            <div class="parent-footer-note">参考标准为演示数据（{{ data ? data.standardVersion : 'DEMO-2026' }}），不作为临床诊断依据。</div>
        </div>
        `
    };
})();
