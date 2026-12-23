const assert = require('node:assert/strict')
const {randomBytes, randomUUID} = require('node:crypto')
const {spawn, spawnSync} = require('node:child_process')
const {once} = require('node:events')
const fs = require('node:fs')
const http = require('node:http')
const https = require('node:https')
const path = require('node:path')

const [jar, dist, tempDir, browserPath, mysql, mysqlPort, redisPort, smtpPort, mailpitPort] = process.argv.slice(2)
const host = '127.0.0.1'
let origin, backend
const receiptPosts = [], salePosts = [], receiptReads = []
let receiptMode = false, saleGate, releaseSale, java, browser, socket
const types = {'.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.svg': 'image/svg+xml', '.png': 'image/png'}
const sleep = ms => new Promise(resolve => setTimeout(resolve, ms))

async function waitFor(label, check, timeout = 14000) {
    const end = Date.now() + timeout
    while (Date.now() < end) {
        const value = await check()
        if (value) return value
        await sleep(100)
    }
    throw new Error(`Timed out: ${label}`)
}

const server = https.createServer({pfx: fs.readFileSync(path.join(tempDir, 'localhost.pfx'))}, async (req, res) => {
    const pathname = new URL(req.url, origin).pathname
    if (!pathname.startsWith('/api/')) {
        const file = path.join(dist, pathname)
        const selected = fs.existsSync(file) && fs.statSync(file).isFile() ? file : path.join(dist, 'index.html')
        res.writeHead(200, {'Content-Type': types[path.extname(selected)] ?? 'application/octet-stream'})
        fs.createReadStream(selected).pipe(res)
        return
    }
    try {
        const chunks = []
        for await (const chunk of req) chunks.push(chunk)
        const body = Buffer.concat(chunks)
        const isReceipt = receiptMode && req.method === 'POST' && /^\/api\/stores\/\d+\/receipts$/.test(pathname)
        const isSale = saleGate && req.method === 'POST' && /^\/api\/stores\/\d+\/sales$/.test(pathname)
        const post = isReceipt || isSale ? {body: body.toString(), key: req.headers['idempotency-key']} : null
        if (isReceipt) receiptPosts.push(post)
        if (isSale) salePosts.push(post)
        const upstreamResponse = await new Promise((resolve, reject) => {
            const upstream = http.request(`${backend}${req.url}`,
                {method: req.method, headers: {...req.headers, host: new URL(backend).host}}, resolve)
            upstream.on('error', reject)
            upstream.setTimeout(15000, () => upstream.destroy(new Error('Backend request timed out')))
            upstream.end(body)
        })
        const responseChunks = []
        for await (const chunk of upstreamResponse) responseChunks.push(chunk)
        const responseBody = Buffer.concat(responseChunks)
        const {statusCode, headers} = upstreamResponse
        if (post) {
            const envelope = JSON.parse(responseBody)
            Object.assign(post, {status: statusCode, id: envelope.data?.id, code: envelope.code})
        }
        if (req.method === 'GET' && /^\/api\/stores\/\d+\/receipts\/\d+$/.test(pathname)) {
            receiptReads.push({path: pathname, status: statusCode})
        }
        if (isReceipt && post === receiptPosts[0]) {
            // Chromium can retry a connection closed before headers arrive.
            delete headers['transfer-encoding']
            res.writeHead(statusCode, {...headers, 'content-length': responseBody.length})
            res.write(responseBody.subarray(0, 1))
            await sleep(150)
            res.destroy()
            return
        }
        if (isSale) await saleGate
        res.writeHead(statusCode, headers)
        res.end(responseBody)
    } catch (error) {
        console.error(`QA proxy failed for ${req.method} ${pathname}: ${error.message}`)
        res.destroy()
    }
})

function sql(query) {
    const result = spawnSync('docker', ['exec', '-i', mysql, 'sh', '-c',
        'MYSQL_PWD="$MYSQL_PASSWORD" exec mysql --batch --skip-column-names -u "$MYSQL_USER" "$MYSQL_DATABASE"'],
    {input: query, encoding: 'utf8', windowsHide: true})
    assert.equal(result.status, 0, 'Isolated MySQL query failed')
    return result.stdout.trim().split(/\s+/).map(Number)
}

async function api(url, body, token, status = 201) {
    const response = await fetch(backend + url, {method: 'POST', headers: {'Content-Type': 'application/json', Origin: origin,
        ...(token ? {Authorization: `Bearer ${token}`} : {})}, body: JSON.stringify(body)})
    const payload = await response.json()
    assert.equal(response.status, status, `${url}: ${payload.code} ${JSON.stringify(payload.errors ?? [])}`)
    return payload.data
}

async function setup() {
    const email = `qa242-${randomUUID().slice(0, 8)}@example.test`
    const password = `Qa9!${randomUUID()}`
    const {verificationId} = await api('/api/auth/owners/email-verifications', {email}, null, 202)
    const message = await waitFor('verification message', async () => {
        const mailbox = `http://${host}:${mailpitPort}/api/v1`
        const {messages} = await (await fetch(`${mailbox}/messages`)).json()
        const match = messages.find(message => message.To.some(to => to.Address === email))
        return match && (await (await fetch(`${mailbox}/message/${match.ID}`)).json())
    })
    const code = message.Text.match(/인증번호:\s*(\d{6})/)[1]
    const {verificationToken} = await api(`/api/auth/owners/email-verifications/${verificationId}/confirm`, {code}, null, 200)
    const {accountId} = await api('/api/auth/owners/signup', {email, password, displayName: 'QA 242', verificationToken})
    assert.match(String(accountId), /^\d+$/)
    const key = randomUUID()
    sql(`INSERT INTO payment(owner_id, provider_code, request_key, merchant_order_id, amount, status, requested_at, approved_at)
         VALUES(${accountId}, 'KAKAOPAY', '${key}', '${key}', 10000, 'APPROVED', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6));
         INSERT INTO entitlement(owner_id, payment_id, acquired_at, starts_at, expires_at)
         VALUES(${accountId}, LAST_INSERT_ID(), UTC_TIMESTAMP(6), UTC_TIMESTAMP(6) - INTERVAL 1 DAY, UTC_TIMESTAMP(6) + INTERVAL 1 DAY);`)
    const {accessToken} = await api('/api/auth/owners/login', {email, password}, null, 200)
    sql(`INSERT INTO store(owner_id, name, created_at, updated_at) VALUES(${accountId}, 'QA 242', UTC_TIMESTAMP(6), UTC_TIMESTAMP(6));`)
    const [store] = sql(`SELECT id FROM store WHERE owner_id=${accountId};`)
    const items = `/api/stores/${store}/items`
    const receiptName = 'QA242 입고 품목', saleName = 'QA242 판매 품목'
    const item = name => ({name, baseUnit: 'EA', itemKind: 'RETAIL', defaultSaleUnitPrice: 1200,
        shortageThreshold: null, overstockThreshold: null})
    const {id: receiptItem} = await api(items, item(receiptName), accessToken)
    const {id: saleItem} = await api(items, item(saleName), accessToken)
    await api(`${items}/${saleItem}/initial-stock`, {quantity: 5}, accessToken)
    return {email, password, store, receiptItem, saleItem, receiptName, saleName}
}

let sequence = 0
const pending = new Map()
function cdp(method, params = {}) {
    const id = ++sequence
    return new Promise((resolve, reject) => {
        if (socket?.readyState !== WebSocket.OPEN) {
            reject(new Error('Browser debugging socket is closed'))
            return
        }
        const timeout = setTimeout(() => {
            pending.delete(id)
            reject(new Error(`Browser command timed out: ${method}`))
        }, 10000)
        pending.set(id, {
            resolve(value) { clearTimeout(timeout); resolve(value) },
            reject(error) { clearTimeout(timeout); reject(error) },
        })
        socket.send(JSON.stringify({id, method, params}))
    })
}
async function evaluate(expression) {
    const value = await cdp('Runtime.evaluate', {expression, awaitPromise: true, returnByValue: true})
    if (value.exceptionDetails) throw new Error(value.exceptionDetails.exception?.description ?? 'Browser evaluation failed')
    return value.result.value
}
const e = JSON.stringify
const button = label => `[...document.querySelectorAll('button')].find(b => b.textContent.trim() === ${e(label)})`
const select = name => `document.querySelector(${e(`[name="${name}"]`)})`
const visible = text => evaluate(`document.body.innerText.includes(${e(text)})`)

async function openBrowser() {
    const profile = path.join(tempDir, 'browser')
    let launchError
    browser = spawn(browserPath, ['--headless=new', '--disable-gpu', '--no-first-run', '--no-default-browser-check',
        '--ignore-certificate-errors', '--disable-background-networking', '--remote-debugging-port=0',
        `--remote-debugging-address=${host}`, `--user-data-dir=${profile}`, '--window-size=1280,900', 'about:blank'],
    {windowsHide: true, stdio: 'ignore'})
    browser.on('error', error => { launchError = error })
    const target = await waitFor('Chromium debugging target', async () => {
        if (launchError) throw launchError
        // On Windows the launcher can exit successfully while the browser starts in another process.
        if (browser.exitCode) throw new Error(`Browser exited with code ${browser.exitCode}`)
        try {
            const [port] = fs.readFileSync(path.join(profile, 'DevToolsActivePort'), 'utf8').split('\n')
            const pages = await (await fetch(`http://${host}:${port.trim()}/json/list`)).json()
            return pages.find(page => page.type === 'page')
        }
        catch { return false }
    })
    socket = new WebSocket(target.webSocketDebuggerUrl)
    await once(socket, 'open')
    socket.addEventListener('close', () => {
        for (const reply of pending.values()) reply.reject(new Error('Browser debugging socket closed'))
        pending.clear()
    })
    socket.addEventListener('message', event => {
        const message = JSON.parse(event.data)
        const reply = pending.get(message.id)
        if (!reply) return
        pending.delete(message.id)
        if (message.error) reply.reject(new Error(message.error.message))
        else reply.resolve(message.result)
    })
    await cdp('Page.navigate', {url: origin})
    await waitFor('frontend origin', () => evaluate(`location.origin === ${e(origin)} && document.readyState !== 'loading'`).catch(() => false))
}

async function fill(name, value) {
    await waitFor(name, () => evaluate(`Boolean(${select(name)})`))
    await evaluate(`(() => {
        const field = ${select(name)};
        if (field.value === ${e(String(value))}) return;
        const prototype = field.tagName === 'SELECT' ? HTMLSelectElement.prototype : HTMLInputElement.prototype;
        Object.getOwnPropertyDescriptor(prototype, 'value').set.call(field, ${e(String(value))});
        field.dispatchEvent(new Event(field.tagName === 'SELECT' ? 'change' : 'input', {bubbles: true}));
    })()`)
}
async function position(label) {
    return waitFor(`enabled ${label}`, () => evaluate(`(() => {
        const b = ${button(label)};
        if (!b || b.matches(':disabled')) return false;
        b.scrollIntoView({block: 'center'});
        const r = b.getBoundingClientRect();
        return {x: r.x + r.width/2, y: r.y + r.height/2};
    })()`))
}
async function clickAt(point, clickCount = 1) {
    await cdp('Input.dispatchMouseEvent', {type: 'mousePressed', button: 'left', ...point, clickCount})
    await cdp('Input.dispatchMouseEvent', {type: 'mouseReleased', button: 'left', ...point, clickCount})
}
const click = async label => clickAt(await position(label))

function receiptSnapshot(store, item) {
    return sql(`SELECT (SELECT COUNT(*) FROM stock_receipt WHERE store_id=${store}),
        (SELECT COUNT(*) FROM stock_receipt_line WHERE item_id=${item}),
        (SELECT COUNT(*) FROM stock_movement m JOIN stock_balance b ON b.id=m.stock_balance_id
           JOIN stock_receipt_line l ON l.id=m.receipt_line_id JOIN stock_receipt r ON r.id=l.stock_receipt_id
           WHERE b.item_id=${item} AND l.item_id=${item} AND r.store_id=${store} AND m.movement_type='RECEIPT'),
        quantity, version FROM stock_balance WHERE item_id=${item};`)
}

async function verifyReceipt(store, item, name) {
    await cdp('Page.navigate', {url: `${origin}/stores/${store}/receipts`})
    await waitFor('receipt item', () => evaluate(`${select('items[0].itemId')}?.textContent.includes(${e(name)})`).catch(() => false))
    assert.deepEqual(receiptSnapshot(store, item), [0, 0, 0, 0, 0])
    const koreaTime = new Date(Date.now() + (9 * 60 - 10) * 60000).toISOString().slice(0, 16)
    await fill('receivedAt', koreaTime)
    await fill('items[0].itemId', item)
    await fill('items[0].quantity', 3)
    receiptMode = true
    await click('실입고 저장')
    await click('저장')
    await waitFor('upstream receipt committed', () => receiptPosts[0]?.status)
    await waitFor('lost-response notification', () => visible('저장 결과를 확인할 수 없습니다.'))
    assert.equal(receiptPosts.length, 1)
    assert.equal(receiptPosts[0].status, 201)
    assert.ok(receiptPosts[0].id)
    assert.equal(await evaluate(`${select('items[0].quantity')}.value`), '3')
    assert.equal(await evaluate(`${select('items[0].itemId')}.value`), String(item))
    assert.equal(await evaluate(`${select('receivedAt')}.value`), koreaTime)
    assert.equal(await evaluate(`${button('실입고 저장')}.matches(':disabled')`), true)
    const afterFirst = receiptSnapshot(store, item)
    assert.deepEqual(afterFirst, [1, 1, 1, 3, 1])
    await click('같은 요청 다시 확인')
    await waitFor('receipt retry response', () => receiptPosts[1]?.status)
    await waitFor('receipt detail result', () => receiptReads.some(result => result.path.endsWith(`/${receiptPosts[0].id}`) && result.status === 200))
    await waitFor('receipt detail rendered', async () => await visible('실입고 상세') && await visible('실입고를 저장했습니다.'))
    assert.equal(receiptPosts.length, 2)
    const [first, second] = receiptPosts
    assert.ok(first.key)
    assert.deepEqual(second, first)
    const afterRetry = receiptSnapshot(store, item)
    assert.deepEqual(afterRetry, afterFirst)
    const result = {firstStatus: first.status, browserFirstResponse: 'JSON body interrupted after headers', retryStatus: second.status,
        sameKey: true, sameBody: true, receiptId: first.id, detailStatus: 200,
        snapshotFields: ['receipt', 'line', 'linkedMovement', 'quantity', 'version'], afterFirst, afterRetry}
    console.log(`PASS 07c ${JSON.stringify(result)}`)
}

async function verifySale(store, item, name) {
    await cdp('Page.navigate', {url: `${origin}/stores/${store}/sales`})
    await waitFor('sale item', () => evaluate(`${select('itemId')}?.textContent.includes(${e(name)})`).catch(() => false))
    await fill('itemId', item)
    await fill('quantity', 2)
    const snapshot = () => sql(`SELECT COUNT(m.id), b.quantity FROM stock_balance b LEFT JOIN stock_movement m
        ON m.stock_balance_id=b.id AND m.movement_type='SALE' WHERE b.item_id=${item} GROUP BY b.id, b.quantity;`)
    const before = snapshot()
    assert.deepEqual(before, [0, 5])
    saleGate = new Promise(resolve => { releaseSale = resolve })
    const save = await position('판매 저장')
    await clickAt(save)
    await clickAt(save, 2)
    const confirm = await position('저장')
    await clickAt(confirm)
    await clickAt(confirm, 2)
    await waitFor('first sale reached backend', () => salePosts[0]?.status)
    const pendingButtonDisabled = await evaluate(`${button('저장 중…')}?.matches(':disabled')`)
    assert.equal(pendingButtonDisabled, true)
    await clickAt(save)
    await sleep(400)
    releaseSale()
    await waitFor('sale response rendered', () => visible('판매를 저장하고 현재고를 갱신했습니다.'))
    const after = snapshot()
    const result = {clicks: 'form and confirm each clicked twice, form clicked again while response held',
        pendingButtonDisabled, requestCount: salePosts.length, statuses: salePosts.map(post => post.status),
        snapshotFields: ['saleMovement', 'quantity'], before, after}
    assert.deepEqual(salePosts.map(post => post.status), [201])
    assert.deepEqual(after, [1, 3])
    console.log(`PASS 03a-1 ${JSON.stringify(result)}`)
}

async function startBackend() {
    // Inherit only operating system settings. The server must use the disposable services.
    const inherited = /^(path|systemroot|windir|temp|tmp|tmpdir|home|userprofile|lang|lc_all)$/i
    const javaEnvironment = Object.fromEntries(Object.entries(process.env).filter(([name]) => inherited.test(name)))
    Object.assign(javaEnvironment, {
        SPRING_PROFILES_ACTIVE: 'local', SERVER_ADDRESS: host, SERVER_PORT: '0', APP_ORIGIN: origin,
        DB_URL: `jdbc:mysql://${host}:${mysqlPort}/stockflow_qa?allowPublicKeyRetrieval=true&sslMode=DISABLED`,
        DB_USERNAME: 'inventory_qa', DB_PASSWORD: process.env.INVENTORY_QA_MYSQL_PASSWORD,
        REDIS_URL: `redis://${host}:${redisPort}`, MAIL_HOST: host, MAIL_PORT: smtpPort,
        JWT_SIGNING_KEY_BASE64: randomBytes(32).toString('base64'),
        EMAIL_VERIFICATION_KEY_BASE64: randomBytes(32).toString('base64'),
    })
    const javaExecutable = process.env.JAVA_HOME
        ? path.join(process.env.JAVA_HOME, 'bin', process.platform === 'win32' ? 'java.exe' : 'java') : 'java'
    java = spawn(javaExecutable, ['-jar', jar], {env: javaEnvironment, cwd: tempDir,
        windowsHide: true, stdio: ['ignore', 'pipe', 'pipe']})
    let logs = '', launchError
    const collect = chunk => { logs = (logs + chunk).slice(-5000) }
    java.stdout.setEncoding('utf8').on('data', collect)
    java.stderr.setEncoding('utf8').on('data', collect)
    java.on('error', error => { launchError = error })
    try {
        const port = await waitFor('backend startup', () => {
            if (launchError) throw launchError
            if (java.exitCode !== null) throw new Error(`Backend exited with code ${java.exitCode}`)
            return logs.match(/Tomcat started on port (\d+)/)?.[1]
        }, 90000)
        backend = `http://${host}:${port}`
    } catch (error) {
        throw new Error(`${error.message}\n${logs}`)
    }
}

async function main() {
    server.listen(0, host)
    await once(server, 'listening')
    origin = `https://${host}:${server.address().port}`
    await startBackend()
    const fixture = await setup()
    await openBrowser()
    const status = await evaluate(`fetch('/api/auth/owners/login', {method:'POST', headers:{'Content-Type':'application/json'},
        body: ${e(JSON.stringify({email: fixture.email, password: fixture.password}))}}).then(r => r.status)`)
    assert.equal(status, 200, 'Browser login')
    await cdp('Page.navigate', {url: `${origin}/stores`})
    await click('열기')
    await waitFor('store selected', () => evaluate(`location.pathname.startsWith(${e(`/stores/${fixture.store}/`)})`).catch(() => false))
    try {
        await verifyReceipt(fixture.store, fixture.receiptItem, fixture.receiptName)
    } catch (error) {
        console.error(`Receipt: ${error.message}`)
        console.error(JSON.stringify(receiptPosts.map(post => ({status: post.status, id: post.id, code: post.code}))))
        console.error(await evaluate('document.body.innerText.slice(0, 1400)').catch(() => ''))
        process.exitCode = 1
    }
    await verifySale(fixture.store, fixture.saleItem, fixture.saleName)
}

main().catch(async error => {
    console.error(error.message)
    if (socket?.readyState === WebSocket.OPEN) {
        const text = await evaluate('document.body.innerText').catch(() => '')
        console.error(String(text).slice(0, 2500))
    }
    process.exitCode = 1
}).finally(async () => {
    releaseSale?.()
    await cdp('Browser.close').catch(() => {})
    socket?.close()
    browser?.kill()
    java?.kill()
    server.closeAllConnections()
    server.close()
})
