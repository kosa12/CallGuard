# CallGuard

Finds redundant downstream HTTP calls in Spring Boot business logic while your existing integration tests run.
No production code changes, no test changes, no collector or database. It only observes: calls are never cached,
suppressed or altered.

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

Java 25+, Spring Boot 4.0, 4.1 or 4.2 (tested), and a servlet web application. Spring Boot 3 is not supported: the
application starts, but no outgoing calls are watched.

## Install

Not on Maven Central yet. Run `mvn install` here, then add to your application:

```xml
<dependency>
    <groupId>io.github.kosa12</groupId>
    <artifactId>callguard-spring-boot-starter</artifactId>
    <version>0.1.0</version>
    <scope>test</scope>
</dependency>
```

Run `mvn verify`. Findings print to the console and are written to `target/callguard/report.json`. In FAIL mode the
failure message lists each call's path.

The run ends with a summary such as `CallGuard: 15 business flow(s), 29 outgoing HTTP call(s), 8 finding(s).` It turns
into a warning when no requests or no outgoing calls were seen, because that means nothing was checked. It cannot tell
when only *some* of your clients are unwatched. Your IDE completes and documents the `callguard.*` properties.

## What CallGuard watches

CallGuard records **outgoing HTTP calls made while your application handles an incoming request**, on the thread
handling that request. It watches a client if Spring gave it to you:

| How the client is made | Watched |
|---|---|
| `RestClient` from the injected `RestClient.Builder` | Yes |
| `RestTemplate` from the injected `RestTemplateBuilder` | Yes |
| HTTP interface (`@HttpExchange` with `@ImportHttpServices`) over `RestClient` | Yes |
| `@Bean` returning `new RestTemplate()` or `RestClient.create()` | Yes |
| `new RestTemplate()` or `RestClient.create()` in a field or method | **No** |
| JDK `HttpClient`, Apache HttpClient used directly, OkHttp | **No** |
| `WebClient`, Feign | **No** |

Apache HttpClient 5 *underneath* `RestClient` or `RestTemplate` is fine. The first three rows need
`spring-boot-restclient` in your application.

Also not recorded: calls on other threads (`@Async`, executors, `CompletableFuture`, parallel streams), calls outside an
incoming request (scheduled jobs, startup code, the test's own calls), and retries made inside the HTTP client itself.

RestTemplate is deprecated by Spring 7.1; prefer `RestClient` in new code.



| Property (`callguard.*`) | Default | Meaning |
|---|---|---|
| `enabled` | `true` | Turn everything off with `false` |
| `mode` | `WARN` | `OFF`, `WARN` (report), `FAIL` (fail the test) |
| `fail-on-confidence` | `LOW` | Lowest confidence that fails a test: `HIGH`, `MEDIUM`, `LOW` |
| `base-packages` | your `@SpringBootApplication` package | Frames shown in call paths |
| `http.enabled` | `true` | |
| `http.methods` | `GET,HEAD` | Methods checked for repetition |
| `http.max-occurrences` | `1` | Allowed identical calls per flow |
| `http.ignore-failed-requests` | `true` | Failed calls do not count (retries) |
| `http.fingerprint-headers` | | Extra headers that distinguish requests (`Authorization`, `Cookie`, tenant and `Accept*` always do) |
| `http.ignored-query-params` | | Query parameters that do not distinguish requests |
| `http.max-invocations-per-flow` | `1000` | Memory bound |
| `exclude.paths` | `/actuator/**,/oauth/token,/health` | Downstream paths never reported (setting it replaces the defaults) |
| `reporting.console` / `reporting.json` | `true` | |
| `reporting.output-directory` | `target/callguard` | |

## Confidence

`HIGH`: sequential repeats from different call paths, or a single repeat. `MEDIUM`: the calls overlapped in time.
`LOW`: one call site 3+ times, which may be polling or a loop. A finding means "potentially redundant", not proven.
A write (POST, PUT, ...) to the same host and port between two reads makes the second read legitimate.

## Parallel tests

A server thread cannot tell by itself which test sent a request. CallGuard knows when:

- the test uses MockMvc;
- the test calls its server with a client built from the injected `RestClient.Builder` or `RestTemplateBuilder`;
- only one test is running against that application context (other contexts may be busy);
- your client sends `X-CallGuard-Test: <ClassName>.<methodName>` (URL-encoded).

Otherwise (e.g. two parallel tests using `RestClient.create` or RestAssured against one server) the test name is left
empty, and in FAIL mode the last of the overlapping tests fails, saying the finding may belong to another one.

> [!NOTE]
> CallGuard adds the `X-CallGuard-Test` header to a test's own calls to `localhost` when the client was built by
> Spring. Application calls to other services are never changed.

## Limitations

- See [What CallGuard watches](#what-callguard-watches) for the clients and threads it cannot see.
- Async servlet requests: the flow ends when the first dispatch returns.
- Test names and FAIL mode need a Spring test (see Parallel tests below).
- `report.json` is written at JVM exit; with several Surefire/Failsafe JVMs, the last one to exit wins.

## Overhead

About 29 µs per recorded call (80-frame stack, Java 25, AMD Ryzen AI 9 465), close to zero outside a request.
It is a microbenchmark of the interceptor alone. Reproduce with `mvn verify -Dcallguard.benchmark=true`.

## Building

`mvn verify` builds and tests everything; `mvn verify -Pcoverage` also writes a coverage report to
`callguard-example/target/site/jacoco-aggregate/`.

`callguard-example` is a shop app with a deliberate redundant call. To see what CallGuard watches, read
[`callguard-example/src/main/java/com/example/shop/clients`](callguard-example/src/main/java/com/example/shop/clients):
one small controller per client style, watched and unwatched, each with a comment. `ClientSupportTest` proves them.

## License

[Apache License 2.0](LICENSE)
