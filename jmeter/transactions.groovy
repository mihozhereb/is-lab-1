import groovy.json.JsonOutput
import groovy.json.JsonSlurperClassic
import org.apache.jmeter.samplers.SampleResult as HttpSample

import java.net.CookieManager
import java.net.CookiePolicy
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.TimeUnit

String baseUrl = props.getProperty('url', 'http://127.0.0.1:8080/islab/api').replaceAll('/+$', '')
String password = props.getProperty('password', 'Lab2Local-2026')
String admin = props.getProperty('admin', 'lab2_admin')
String adminPassword = props.getProperty('adminPassword', password)
boolean strict = props.getProperty('strict', 'true').toBoolean()
int repetitions = props.getProperty('repetitions', '12').toInteger()
assert repetitions in 1..100 : 'repetitions must be in 1..100'

def newSession = {
    HttpClient.newBuilder().cookieHandler(new CookieManager(null, CookiePolicy.ACCEPT_ALL))
        .connectTimeout(Duration.ofSeconds(5)).build()
}

def call = { HttpClient session, String method, String path, Object body = null, Map headers = [:] ->
    String label = method + ' ' + path
    def request = HttpRequest.newBuilder(URI.create(baseUrl + '/' + path)).timeout(Duration.ofSeconds(12))
    headers.each { key, value -> request.header(key, value.toString()) }
    if (body != null) {
        request.header('Content-Type', 'application/json')
        request.method(method, HttpRequest.BodyPublishers.ofString(JsonOutput.toJson(body)))
    } else {
        request.method(method, HttpRequest.BodyPublishers.noBody())
    }

    def result = new HttpSample()
    result.sampleLabel = label
    result.sampleStart()
    try {
        def response = session.send(request.build(), HttpResponse.BodyHandlers.ofString())
        result.responseCode = response.statusCode().toString()
        result.setResponseData(response.body(), 'UTF-8')
        result.successful = true
        Object json = response.body().isEmpty() ? null : new JsonSlurperClassic().parseText(response.body())
        return [code: response.statusCode(), json: json]
    } catch (Exception e) {
        result.responseMessage = e.message
        result.successful = false
        throw e
    } finally {
        result.sampleEnd()
        SampleResult.addSubResult(result)
    }
}

def checked = { response, int status ->
    assert response.code == status : "Expected HTTP ${status}, got ${response}"
    response.json
}

def named = { name -> 'products?name=' + URLEncoder.encode(name, 'UTF-8') }
def product = { String name, Number x, Number y = 0 ->
    [
        name: name, partNumber: name, rating: 4, manufactureCost: 25.5, price: 99,
        coordinates: [x: x, y: y],
        manufacturer: [name: name, fullName: name, annualTurnover: 200, employeesCount: 2,
                       postalAddress: [street: name, zipCode: '190000', town: [name: name, x: 1, y: 1]]],
        owner: [name: name, location: [name: name, x: 1, y: 1],
                hairColor: 'BROWN', weight: 75, nationality: 'RUSSIA']
    ]
}

if (Parameters == 'setup') {
    String run = props.getProperty('runId', 'lab2_' + System.currentTimeMillis())
    assert run ==~ /[A-Za-z0-9_-]{3,30}/
    String offset = props.getProperty('coordinateBase', String.valueOf(-System.currentTimeMillis()))
    def suite = new ConcurrentHashMap()
    suite.putAll([run: run, offset: new BigDecimal(offset), barrier: new CyclicBarrier(2)])
    props.put('lab2.suite', suite)
    assert call(newSession(), 'GET', 'imports').code == 401
    def administrator = newSession()
    checked(call(administrator, 'POST', 'auth/login', [username: admin, password: adminPassword]), 200)
    2.times { n ->
        checked(call(newSession(), 'POST', 'auth/register', [username: "${run}_u${n}", password: password]), 200)
    }
    suite.fixture = checked(call(administrator, 'POST', 'products', product("${run}_ref", suite.offset)), 201)
    return
}

def suite = props.get('lab2.suite')
assert suite != null
int actor = ctx.getThreadNum()
String prefix = suite.run
BigDecimal offset = suite.offset
def self = newSession()
String username = "${prefix}_u${actor}"
checked(call(self, 'POST', 'auth/login', [username: username, password: password]), 200)

def sync = { suite.barrier.await(30, TimeUnit.SECONDS) }
def refProduct = { String name, String part, original = suite.fixture ->
    def doc = product(name, 0)
    doc.partNumber = part
    doc.coordinates = [id: original.coordinates.id]
    doc.manufacturer = [id: original.manufacturer.id]
    doc.owner = [id: original.owner.id]
    doc
}
def editProduct = { original, String name ->
    refProduct(name, original.partNumber, original)
}
def productPath = { original ->
    String path = "products/${original.id}"
    original.version == null ? path : path + "?version=${original.version}"
}
def removeProduct = { original ->
    call(self, 'DELETE', productPath(original))
}

def original = checked(call(self, 'POST', 'products', refProduct("${prefix}_crud_${actor}", "${prefix}_crud_${actor}")), 201)
def edited = checked(call(self, 'PUT', productPath(original), editProduct(original, original.name + '_edited')), 200)
assert checked(call(self, 'GET', "products/${original.id}"), 200).name == edited.name
if (strict) {
    assert original.version != null && edited.version != null && original.version != edited.version
    assert call(self, 'PUT', productPath(original), editProduct(original, original.name + '_stale')).code == 409
    assert removeProduct(original).code == 409
}
checked(removeProduct(edited), 204)
assert call(self, 'GET', "products/${original.id}").code == 404

def successfulName = "${prefix}_import_${actor}"
def good = [product(successfulName + '_a', offset + 10 + actor * 10),
            product(successfulName + '_b', offset + 11 + actor * 10)]
def success = checked(call(self, 'POST', 'imports', good), 201)
assert success.status == 'SUCCESS' && success.importedCount == 2 && success.username == username
good.each { row -> assert checked(call(self, 'GET', named(row.name)), 200).total == 1 }
String rolledBack = "${prefix}_rollback_${actor}"
def broken = [product(rolledBack, offset + 12 + actor * 10), product(rolledBack + '_bad', offset + 13 + actor * 10)]
broken[1].rating = -1
def rejected = checked(call(self, 'POST', 'imports', broken), 400)
assert rejected.fieldErrors['records[2].rating']
assert checked(call(self, 'GET', named(rolledBack)), 200).total == 0
assert checked(call(self, 'GET', 'organizations?name=' + rolledBack), 200).total == 0
assert checked(call(self, 'GET', 'persons?name=' + rolledBack), 200).total == 0
assert checked(call(self, 'GET', 'addresses?street=' + rolledBack), 200).total == 0
assert checked(call(self, 'GET', 'locations?name=' + rolledBack), 200).total == 0
assert !checked(call(self, 'GET', 'coordinates/all'), 200).any { it.x == offset + 12 + actor * 10 && it.y == 0 }

String duplicateName = "${prefix}_file_duplicate_${actor}"
def duplicated = [refProduct(duplicateName, duplicateName + '_a'), refProduct(duplicateName, duplicateName + '_b')]
assert checked(call(self, 'POST', 'imports', duplicated), 409).fieldErrors['records[2].name']
assert checked(call(self, 'GET', named(duplicateName)), 200).total == 0

def history = checked(call(self, 'GET', 'imports?size=100'), 200).items
assert history.every { it.username == username }
assert history.any { it.id == success.id && it.importedCount == 2 && it.status == 'SUCCESS' }
def failures = history.findAll { it.status == 'FAILED' }
assert failures.size() == 2 && failures.every { it.importedCount == null }
suite["history_${actor}".toString()] = [success.id] + failures*.id
sync()
if (actor == 0) {
    def administrator = newSession()
    checked(call(administrator, 'POST', 'auth/login', [username: admin, password: adminPassword]), 200)
    def all = checked(call(administrator, 'GET', 'imports?size=100'), 200).items
    assert all*.id.containsAll(suite.history_0 + suite.history_1)
    assert all*.username.containsAll(["${prefix}_u0".toString(), "${prefix}_u1".toString()])
    log.info('LAB2 ' + JsonOutput.toJson([check: 'import_history_and_rollback', ok: true]))
}
sync()

List violations = []
def race = { String label, int iteration, Closure prepare, Closure compete, Closure verify ->
    if (actor == 0) suite.input = prepare()
    sync()
    suite["result_${actor}".toString()] = compete(suite.input)
    sync()
    if (actor == 0) {
        List responses = [suite.result_0, suite.result_1]
        Map outcome = verify(suite.input, responses)
        Map line = [check: label, iteration: iteration + 1, statuses: responses*.code,
                    millis: System.currentTimeMillis()] + outcome
        log.info('LAB2 ' + JsonOutput.toJson(line))
        if (!outcome.ok) violations.add(line)
    }
    sync()
}

def newTarget = { String label, int n ->
    String name = "${prefix}_${label}_${n}"
    checked(call(self, 'POST', 'products', refProduct(name, name)), 201)
}
def oneWrite = { List responses, int goodCode, List conflicts = [409] ->
    def codes = responses*.code
    codes.count(goodCode) == 1 && codes.every { it == goodCode || it in conflicts }
}
def verifyCreated = { String name, List responses, List successes ->
    def codes = responses*.code
    long stored = checked(call(self, 'GET', named(name)), 200).total
    [stored: stored, ok: stored == 1 && codes.count { it in successes } == 1 && codes.every { it in successes || it == 409 }]
}

repetitions.times { n ->
    race('update_update', n, { newTarget('upd', n) }, { target ->
        call(self, 'PUT', productPath(target), editProduct(target, target.name + "_${actor}"))
    }, { target, results ->
        def finalState = checked(call(self, 'GET', "products/${target.id}"), 200)
        def winner = results.find { it.code == 200 }
        [finalName: finalState.name, ok: oneWrite(results, 200) && finalState.name == winner?.json?.name]
    })

    race('update_delete', n, { newTarget('upd_del', n) }, { target ->
        actor == 0 ? call(self, 'PUT', productPath(target), editProduct(target, target.name + '_edited'))
                   : removeProduct(target)
    }, { target, results ->
        def state = call(self, 'GET', "products/${target.id}")
        def codes = results*.code
        boolean correct = (codes[1] == 204 && codes[0] in [404, 409] && state.code == 404) ||
            (codes == [200, 409] && state.code == 200 && state.json.name == target.name + '_edited')
        [finalStatus: state.code, ok: correct]
    })

    race('delete_delete', n, { newTarget('del', n) }, { target -> removeProduct(target) }, { target, results ->
        int status = call(self, 'GET', "products/${target.id}").code
        [finalStatus: status, ok: oneWrite(results, 204, [404, 409]) && status == 404]
    })

    race('name_manufacturer', n, { "${prefix}_key_${n}".toString() }, { name ->
        call(self, 'POST', 'products', refProduct(name, name + "_${actor}"))
    }, { name, results -> verifyCreated(name, results, [201]) })

    race('coordinate_sum', n, { offset + 100 + n }, { x ->
        def coordinates = actor == 0 ? [x: x + 0.1, y: 0.2] : [x: x + 0.15, y: 0.15]
        call(self, 'POST', 'coordinates', coordinates)
    }, { x, results ->
        int stored = checked(call(self, 'GET', 'coordinates/all'), 200)
            .count { it.x + it.y == x + 0.3 }
        [stored: stored, ok: stored == 1 && oneWrite(results, 201)]
    })

    race('create_import', n, { "${prefix}_create_import_${n}".toString() }, { name ->
        def doc = refProduct(name, name + "_${actor}")
        actor == 0 ? call(self, 'POST', 'products', doc) : call(self, 'POST', 'imports', [doc])
    }, { name, results -> verifyCreated(name, results, [201]) })
}

if (strict && !violations.isEmpty()) {
    SampleResult.setSuccessful(false)
    SampleResult.setResponseMessage("${violations.size()} invariants failed, see LAB2 lines in jmeter.log")
    SampleResult.setResponseData(JsonOutput.toJson(violations), 'UTF-8')
}
