# CallGuard

[![Maven Central](https://img.shields.io/maven-central/v/io.github.kosa12/callguard-parent)](https://mvnrepository.com/artifact/io.github.kosa12/callguard-parent)

Finds redundant downstream HTTP calls in your Spring Boot business logic while your existing integration tests run.
You add one test dependency. No production code changes, no test changes, no collector or database. CallGuard only
observes: your calls are never cached, suppressed or altered.

```
CallGuard - HTTP001
Potentially redundant downstream HTTP request

Test: OrderFlowIT.functionallyCorrectButFetchesCustomerTwice
Business flow: POST /orders

Request: GET http://customer-service/customers/42
Occurrences: 2

First invocation (62ms):
  OrderController.createOrder(OrderController.java:19)
  OrderService.createOrder(OrderService.java:25)
  CustomerClient.getCustomer(CustomerClient.java:19)

Second invocation (3ms):
  ...
  OrderService.createOrder(OrderService.java:27)
  PricingService.calculate(PricingService.java:16)
  DiscountService.getDiscountPercent(DiscountService.java:17)
  CustomerClient.getCustomer(CustomerClient.java:19)

Paths diverge in OrderService.createOrder (line 25 vs 27)
Confidence: HIGH
```

## Requirements

- Java 21 or newer
- Spring Boot 4.0, 4.1 or 4.2 (3.5 and older are not supported)
- A servlet web application
- Integration tests that start the Spring context and send requests to your application (`@SpringBootTest` with a real
  port or MockMvc)

## Getting started

### 1. Add the dependency

CallGuard is on Maven Central. Add it to your application:

```xml
<dependency>
    <groupId>io.github.kosa12</groupId>
    <artifactId>callguard-spring-boot-starter</artifactId>
    <version>0.5.0</version>
    <scope>test</scope>
</dependency>
```

### 2. Run your tests

```
mvn verify
```

Findings are printed to the console and written to `target/callguard/`: open `report.html` in a browser, or read
`report.json` from a script. The HTML report shows a finding hit by several tests once, groups them by the route that
handled the request (such as `/users/{name}`), puts what is not in your baseline first, and needs no network or scripts.

Each line of a call path links to the source file, with the calling lines highlighted, as in a coverage report. Notes
under those lines say which call passes there, where it goes next, where the paths diverge and which request is repeated. A
finding reached in different ways lists each of them, and every one has source pages of its own. The pages are written to `sources/` next to `report.html`, so **keep the whole `target/callguard/` directory** when you
archive it in CI.

> [!WARNING]
> The source pages are copies of your files, including anything hardcoded in them. If the report travels further than
> your repository may, set `callguard.reporting.sources=false`.

Sources are looked for in `src/main/java` and `src/main/kotlin` of the module under test and of the modules beside it.
Add others, such as generated code, with `callguard.reporting.source-directories`.

The run ends with a summary:

```
CallGuard: 15 business flow(s), 29 outgoing HTTP call(s), 8 finding(s).
```

A warning means nothing was checked:

- **No business flows:** no incoming request was handled in the JVM that printed it. If your tests call an application
  running as a separate process or container, see [below](#tests-that-call-a-separately-running-application).
- **No outgoing calls:** see [What is watched](#what-is-watched).

The warning cannot tell you when only *some* of your clients are unwatched.

#### Tests that call a separately running application

CallGuard works inside the application's process. A copy on your tests' classpath only sees the tests, so it prints
`0 business flow(s)` however much the application does. To check such a setup:

1. Add the dependency to the application under test, through a Maven profile or a test image. Do not ship it to
   production.
2. Findings are printed to the **application's** console, and the reports are written **when the application stops**
   (cleanly: a killed process writes nothing), relative to its working directory.
3. `FAIL` mode cannot fail your tests from there, and findings have no test name. Have your build read `report.json`.

### 3. Optionally, fail the build

By default CallGuard only reports. To fail the test that causes a finding:

```
mvn verify -Dcallguard.mode=FAIL
```

or set it per test with `@SpringBootTest(properties = "callguard.mode=FAIL")`, or for all tests in
`src/test/resources/config/application.properties`. The failure message lists the path of each call.

## Adopting it in an existing application

A baseline lets you fail the build on **new** redundant calls while you still have old ones to fix. It is off unless you
set a file.

1. Record the current findings, running your whole suite, and commit the file:

   ```
   mvn verify -Dcallguard.baseline.file=callguard-baseline.txt -Dcallguard.baseline.update=true
   ```

2. Point your tests at it, for example in `src/test/resources/config/application.properties`:

   ```properties
   callguard.mode=FAIL
   callguard.baseline.file=callguard-baseline.txt
   ```

The path is relative to the directory the tests run in (the module directory with Maven). Findings in the file are still
reported, but do not fail tests. Each line is one finding:

```
HTTP001 | GET /carts/{id} | GET http://localhost/customers/{id}
```

- A finding is recognised by the rule, the incoming endpoint and the downstream request. Line numbers and test names do
  not matter.
- Path segments containing a digit (except versions such as `v2`) become `{id}`, query values are ignored, and local
  addresses lose their port, so different test data and random ports still match.
- Names and other IDs without digits cannot be recognised: replace that segment with `*`.
- Updating only adds lines. Delete a line once the call is fixed, so that it cannot come back unnoticed.
- A failure message includes the line to add if you decide to accept the finding.
- If the file cannot be read, nothing is accepted and CallGuard logs a warning.

## When a finding is expected

A finding means "potentially redundant", not proven. If a repeated call is intentional:

- exclude the downstream path: `callguard.exclude.paths=/health,/flags/**` (this replaces the defaults);
- allow more identical calls per request: `callguard.http.max-occurrences=2`;
- if a header makes the requests different, name it: `callguard.http.fingerprint-headers=X-Region`.

Already handled for you: a failed call followed by a retry is not counted, a write (POST, PUT, ...) between two reads
makes the second read legitimate, and a call that your own `RestClient` or `RestTemplate` interceptor answers from a cache
is not counted (this needs [the agent](#the-java-agent)).

### Writes

By default any write to the same host and port counts, which is cautious: an unrelated `POST /audit-log` hides a
duplicate read. If that is too broad, for example because everything goes through one gateway:

- `callguard.http.read-only-paths=/search,/graphql,/audit-log` names paths that change nothing, so they never count.
  Only list a GraphQL endpoint if your application sends no mutations to it.
- `callguard.http.write-invalidates` sets how far a write reaches:
  - `host` (default): every read of the same host and port;
  - `resource`: only the written path, what is under it and what is above it. `PUT /customers/42` covers reads of
    `/customers/42`, `/customers/42/address` and `/customers`, but not `/orders`;
  - `none`: writes never make a repeated read legitimate.

With `resource` or `none` you may see findings that are fine, since CallGuard cannot know that `POST /orders` also
changes a customer.

## Confidence

Each finding has one of these:

- **`HIGH`**: the same request was made again, one after the other, from different places or once more from the same
  place.
- **`MEDIUM`**: the identical calls overlapped in time.
- **`LOW`**: one call site made the request 3 or more times, which may be polling or an intentional loop.

In FAIL mode, `callguard.fail-on-confidence` sets the lowest level that fails a test.

## What is watched

CallGuard checks the outgoing HTTP calls your application makes **while handling an incoming request, on the thread
handling that request**.

Watched, however the client is created (injected, `new`, a static factory, a field, a local variable or a bean):

- `RestClient`, including HTTP interfaces (`@HttpExchange`) built on it
- `RestTemplate`
- Apache HttpClient 4, and 5 with its classic (blocking) API
- JDK `java.net.http.HttpClient`, both `send` and `sendAsync`
- `WebClient`, when the request is subscribed on the request thread: `.block()`, `Mono.zip`, `Mono.when`. **Not** a
  request chained after another one, as in `first.flatMap(x -> second)`
- Libraries that run on one of these, such as Feign configured with Apache HttpClient

**Not** watched:

- Apache async clients (`HttpAsyncClient`)
- `HttpURLConnection` used directly
- OkHttp
- Calls on other threads (`@Async`, executors, `CompletableFuture.supplyAsync`, parallel streams)
- Calls outside an incoming request (scheduled jobs, startup code, your tests' own calls)
- Retries made inside an HTTP client

A GET with a body is only compared with others when the client is a `RestClient` or `RestTemplate` built by Spring or
declared as a bean. From other clients it is counted but never reported, because CallGuard does not read its body.

### The Java agent

To watch clients that Spring did not create, CallGuard attaches a Java agent to the test JVM when the first application
context starts. It hooks the send methods of the clients above and changes nothing they do.

Java prints `A Java agent has been loaded dynamically`, and a future Java release will require you to allow this. To
allow it now, which also silences the warning:

```xml
<plugin>
    <groupId>org.apache.maven.plugins</groupId>
    <artifactId>maven-surefire-plugin</artifactId>
    <configuration>
        <argLine>-XX:+EnableDynamicAgentLoading</argLine>
    </configuration>
</plugin>
```

Add the same to `maven-failsafe-plugin` if you use it. If something else already sets `argLine`, such as JaCoCo, use
`@{argLine} -XX:+EnableDynamicAgentLoading`.

To do without the agent, set `callguard.http.instrument-clients=false`; only clients built from Spring's builders or
declared as beans are then watched (`WebClient` is not watched at all without the agent). The same applies if your JVM refuses the agent, and CallGuard logs a warning.

## Parallel tests

Skip this if your tests run one at a time.

To name the test in a finding, and to fail the right one, CallGuard has to know which test sent a request. It knows
when:

- the test uses MockMvc;
- the test calls your server with a client built from the injected `RestClient.Builder` or `RestTemplateBuilder`;
- only one test is running against that application context;
- your client sends `X-CallGuard-Test: <ClassName>.<methodName>` (URL-encoded).

Otherwise the test name is left empty, and in FAIL mode the last of the overlapping tests fails, saying the finding may
belong to another one.

> [!NOTE]
> CallGuard adds the `X-CallGuard-Test` header to your tests' own calls to `localhost` when the client was built by
> Spring. Your application's calls to other services are never changed.

## Configuration

All properties are optional, and your IDE completes and documents them.

| Property (`callguard.*`) | Default | Meaning |
|---|---|---|
| `enabled` | `true` | `false` turns CallGuard off |
| `mode` | `WARN` | `OFF`, `WARN` (report), `FAIL` (also fail the test) |
| `fail-on-confidence` | `LOW` | Lowest confidence that fails a test: `HIGH`, `MEDIUM`, `LOW` |
| `base-packages` | your `@SpringBootApplication` package | Packages shown in call paths |
| `http.enabled` | `true` | Check outgoing HTTP calls |
| `http.instrument-clients` | `true` | Use the Java agent |
| `http.methods` | `GET,HEAD` | Methods checked for repetition: any of `GET`, `HEAD`, `OPTIONS` |
| `http.max-occurrences` | `1` | Allowed identical calls per request |
| `http.ignore-failed-requests` | `true` | Failed calls do not count |
| `http.fingerprint-headers` | | Extra headers that make requests different (`Authorization`, `Cookie`, tenant and `Accept*` always do) |
| `http.ignored-query-params` | | Query parameters that do not make requests different |
| `http.max-invocations-per-flow` | `1000` | Most calls recorded per request; a warning says when there were more |
| `http.write-invalidates` | `host` | How far a write reaches: `host`, `resource`, `none` |
| `http.read-only-paths` | | Paths that change nothing, whatever the method |
| `exclude.paths` | `/actuator/**,/oauth/token,/health` | Downstream paths never reported |
| `baseline.file` | | File of accepted findings; no baseline unless set |
| `baseline.update` | `false` | Add this run's findings to the file and fail nothing |
| `reporting.console` | `true` | Print findings and the summary |
| `reporting.json` | `true` | Write `report.json` |
| `reporting.html` | `true` | Write `report.html` |
| `reporting.sources` | `true` | Include the source files named in findings |
| `reporting.source-directories` | | Source directories to search besides the conventional ones |
| `reporting.output-directory` | `target/callguard` | Where the reports go |

## Good to know

- Request headers and bodies are kept only as hashes, and secret-looking query values are masked in reports.
- For asynchronous servlet requests, checking stops when the first dispatch returns.
- Test names and FAIL mode need a Spring test.
- With several Surefire or Failsafe JVMs, the last one to exit writes the reports.
- Recording costs about 29 µs per outgoing call in a microbenchmark, and close to nothing outside a request.

## Examples

[`callguard-example`](callguard-example) is a small shop application with a deliberate redundant call. Its
[`clients`](callguard-example/src/main/java/com/example/shop/clients) package has one commented controller per client
family, watched and unwatched.

## License

[Apache License 2.0](LICENSE)
