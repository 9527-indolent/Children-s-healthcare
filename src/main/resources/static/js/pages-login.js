(function () {
    window.PageComponents = window.PageComponents || {};
    window.PageComponents.Login = {
        data() {
            return {
                username: '',
                password: '',
                loading: false,
                error: '',
                success: '',
                mode: 'login',
                registerForm: { username: '', realName: '', password: '', confirmPassword: '' },
                registering: false,
                registerError: '',
                accounts: [],
                icons: App.iconPaths
            };
        },
        mounted() {
            this.loadAccounts();
            if (this.$route.query.demo) {
                this.quickLogin(this.$route.query.demo);
            } else if (App.store.token && App.store.user) {
                this.$router.replace(App.defaultPath(App.store.user.roleCode));
            }
        },
        methods: {
            async loadAccounts() {
                try {
                    this.accounts = await App.api('/auth/demo-accounts');
                } catch (e) {
                    this.accounts = [];
                }
            },
            async login() {
                this.error = '';
                this.success = '';
                if (!this.username || !this.password) {
                    this.error = '请输入账号和密码';
                    return;
                }
                this.loading = true;
                try {
                    const data = await App.api('/auth/login', {
                        method: 'POST',
                        body: { username: this.username.trim(), password: this.password }
                    });
                    App.setAuth(data.token, data.user);
                    const target = this.$route.query.redirect || App.defaultPath(data.user.roleCode);
                    this.$router.replace(target);
                } catch (e) {
                    this.error = e.message;
                } finally {
                    this.loading = false;
                }
            },
            switchMode(mode) {
                this.mode = mode;
                this.error = '';
                this.success = '';
                this.registerError = '';
            },
            async register() {
                this.registerError = '';
                const form = this.registerForm;
                if (!form.username.trim() || !form.realName.trim() || !form.password || !form.confirmPassword) {
                    this.registerError = '请完整填写注册信息';
                    return;
                }
                if (!/^[A-Za-z0-9_]{4,20}$/.test(form.username.trim())) {
                    this.registerError = '账号需为 4–20 位字母、数字或下划线';
                    return;
                }
                if (form.realName.trim().length < 2 || form.realName.trim().length > 20) {
                    this.registerError = '姓名长度需为 2–20 个字符';
                    return;
                }
                if (form.password.length < 6 || form.password.length > 32) {
                    this.registerError = '密码长度需为 6–32 位';
                    return;
                }
                if (form.password !== form.confirmPassword) {
                    this.registerError = '两次输入的密码不一致';
                    return;
                }
                this.registering = true;
                try {
                    const data = await App.api('/auth/register', {
                        method: 'POST',
                        body: {
                            username: form.username.trim(),
                            realName: form.realName.trim(),
                            password: form.password,
                            confirmPassword: form.confirmPassword
                        }
                    });
                    this.username = data.username;
                    this.password = '';
                    this.registerForm = { username: '', realName: '', password: '', confirmPassword: '' };
                    this.mode = 'login';
                    this.success = data.message || '注册成功，请使用新账号登录';
                    this.error = '';
                } catch (e) {
                    this.registerError = e.message;
                } finally {
                    this.registering = false;
                }
            },
            quickLogin(username) {
                this.username = username;
                this.password = '123456';
                this.login();
            }
        },
        template: `
        <div class="login-page">
            <div class="login-brand">
                <div class="brand-badge">
                    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.7">
                        <path d="M20.8 4.6a5.5 5.5 0 0 0-7.8 0L12 5.7l-1-1.1a5.5 5.5 0 0 0-7.8 7.8l1 1.1L12 21l7.8-7.5 1-1.1a5.5 5.5 0 0 0 0-7.8z"/>
                        <path d="M8 12h2.2l1.3-3 2.2 6 1.2-3H17"/>
                    </svg>
                </div>
                <div class="brand-overline">CHILD CARE · HEALTH MANAGEMENT</div>
                <h1>儿童智慧医护管理系统</h1>
                <p class="brand-sub">从建档、预约、接诊，到用药安全校验与生长监测，陪伴每一位儿童健康成长。</p>
                <div class="feature-list">
                    <div class="feature-item"><span class="feature-dot"></span>儿童档案建档查重与过敏史管理</div>
                    <div class="feature-item"><span class="feature-dot"></span>处方用药安全三级校验：通过 / 软提示 / 硬拦截</div>
                    <div class="feature-item"><span class="feature-dot"></span>生长发育曲线与偏离预警</div>
                    <div class="feature-item"><span class="feature-dot"></span>家长端预约、就诊记录与报告查看</div>
                </div>
                <div class="brand-note">课程演示版 · 软件工程 2402 第九组</div>
            </div>
            <div class="login-panel">
                <div class="login-card">
                    <div class="login-card-head">
                        <h2>{{ mode === 'login' ? '欢迎登录' : '注册家长账号' }}</h2>
                        <p v-if="mode === 'login'">选择演示账号，或输入账号密码</p>
                        <p v-else>注册账号默认角色为家长，可用于绑定儿童、预约和查看记录</p>
                    </div>
                    <form v-if="mode === 'login'" @submit.prevent="login" class="login-form">
                        <label class="form-field">
                            <span>账号</span>
                            <input v-model="username" autocomplete="username" placeholder="请输入账号">
                        </label>
                        <label class="form-field">
                            <span>密码</span>
                            <input v-model="password" type="password" autocomplete="current-password" placeholder="请输入密码">
                        </label>
                        <div v-if="success" class="form-success">{{ success }}</div>
                        <div v-if="error" class="form-error">{{ error }}</div>
                        <button class="btn primary block login-btn" type="submit" :disabled="loading">
                            {{ loading ? '登录中…' : '登 录' }}
                        </button>
                    </form>
                    <form v-else @submit.prevent="register" class="login-form">
                        <label class="form-field">
                            <span>账号</span>
                            <input v-model="registerForm.username" autocomplete="username" maxlength="20"
                                   placeholder="4–20 位字母、数字或下划线">
                        </label>
                        <label class="form-field">
                            <span>姓名</span>
                            <input v-model="registerForm.realName" maxlength="20" placeholder="请输入姓名">
                        </label>
                        <label class="form-field">
                            <span>密码</span>
                            <input v-model="registerForm.password" type="password" autocomplete="new-password"
                                   maxlength="32" placeholder="6–32 位密码">
                        </label>
                        <label class="form-field">
                            <span>确认密码</span>
                            <input v-model="registerForm.confirmPassword" type="password" autocomplete="new-password"
                                   maxlength="32" placeholder="请再次输入密码">
                        </label>
                        <div v-if="registerError" class="form-error">{{ registerError }}</div>
                        <button class="btn primary block login-btn" type="submit" :disabled="registering">
                            {{ registering ? '注册中…' : '注 册' }}
                        </button>
                    </form>
                    <div class="login-switch" v-if="mode === 'login'">
                        还没有账号？
                        <button type="button" class="link-btn" @click="switchMode('register')">注册家长账号</button>
                    </div>
                    <div class="login-switch" v-else>
                        已有账号？
                        <button type="button" class="link-btn" @click="switchMode('login')">返回登录</button>
                    </div>
                    <template v-if="mode === 'login'">
                        <div class="demo-head">
                            <span>演示账号一键进入</span>
                            <em>密码均为 123456</em>
                        </div>
                        <div v-if="accounts.length" class="demo-grid">
                            <button v-for="a in accounts" :key="a.username" class="demo-card" :class="'role-' + a.roleCode.toLowerCase()"
                                    type="button" @click="quickLogin(a.username)" :disabled="loading">
                                <span class="demo-role">{{ a.roleName }}</span>
                                <strong>{{ a.realName }}</strong>
                                <small>{{ a.description }}</small>
                            </button>
                        </div>
                        <div v-else class="demo-loading">正在加载演示账号…</div>
                    </template>
                    <p class="login-hint">演示数据仅用于课程展示，不作为真实医疗建议。</p>
                </div>
            </div>
        </div>
        `
    };
})();
