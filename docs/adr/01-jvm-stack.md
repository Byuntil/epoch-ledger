# ADR-01 근거 · Kotlin/JVM 버전 선정표

[프로젝트 README](../../README.md) · [기술 결정](README.md) · 연구 R01~R10 · 실험

**확인일 2026-12-19 · S01 빌드 관문 통과 2026-12-20**. Java/Spring 경험이 있고 Kotlin은 처음인 1인이 대상이다. 최신판을 각각 강제하지 않고 **Boot가 검증한 의존성 묶음, JDK 25, 보안 수정된 빌드 도구**를 우선한다. 아래 표는 문서·공식 배포 메타데이터로 선정한 값이며, 실제 빌드 결과는 [4절](#4-s01-빌드-관문-결과--2026-12-20)에 있다. 잠금 파일은 아직 없다.

## 1. 시작 조합

|대상|확인한 안정판|프로젝트 선정|이유와 1차 자료|
|---|---|---|---|
|Kotlin/JVM·Kotlin Gradle Plugin(KGP)|2.5.0 (12월 2일)|**2.4.21** (10월 8일)|[릴리스 이력](https://kotlinlang.org/docs/releases.html)과 [Boot 4.2.1의 버전 속성](https://github.com/spring-projects/spring-boot/blob/v4.2.1/gradle.properties)을 대조. Boot 기본선을 유지하고 최신 언어 변경을 첫 프로젝트의 변수에서 뺀다.|
|Kotlin 플러그인·런타임|2.5.0 계열|`jvm`, `plugin.spring`, `plugin.jpa`, `kotlin-stdlib`, `kotlin-reflect` **모두 2.4.21**|[Boot의 Kotlin 요구사항](https://docs.spring.io/spring-boot/reference/features/kotlin.html) · [Kotlin BOM](https://repo.maven.apache.org/maven2/org/jetbrains/kotlin/kotlin-bom/2.4.21/kotlin-bom-2.4.21.pom). 컴파일러만 올리거나 라이브러리만 섞지 않는다.|
|JDK 25 LTS·가상 스레드·JFR·HTTP|선택한 배포판의 25 계열 GA|**Eclipse Temurin 25.0.5.1+2**, HotSpot|Adoptium [Linux ARM64](https://api.adoptium.net/v3/assets/latest/25/hotspot?architecture=aarch64&image_type=jdk&os=linux&vendor=eclipse)·[macOS ARM64](https://api.adoptium.net/v3/assets/latest/25/hotspot?architecture=aarch64&image_type=jdk&os=mac&vendor=eclipse) 응답과 [고정 릴리스](https://github.com/adoptium/temurin25-binaries/releases/tag/jdk-25.0.5.1%2B2) 기준. JVM 기능은 별도 라이브러리 버전이 없다. [Oracle JDK의 빌드 번호](https://www.oracle.com/java/technologies/javase/25all-relnotes.html)와 섞지 않는다.|
|Spring Boot·Gradle 플러그인·스타터|4.2.1 (12월 17일 발표)|**4.2.1**|[Spring의 Maven Central 배포 공지](https://spring.io/blog/2026/12/17/spring-boot-4-2-1-available-now/) · [GitHub 릴리스](https://github.com/spring-projects/spring-boot/releases/tag/v4.2.1)(12월 18일 UTC 게시) · [배포 BOM](https://repo.maven.apache.org/maven2/org/springframework/boot/spring-boot-dependencies/4.2.1/spring-boot-dependencies-4.2.1.pom). 일반 문서보다 고정 릴리스 우선.|
|Spring MVC·트랜잭션|7.1.1|**Spring Framework 7.1.1**|[Framework BOM](https://repo.maven.apache.org/maven2/org/springframework/spring-framework-bom/7.1.1/spring-framework-bom-7.1.1.pom)의 `spring-webmvc`·`spring-tx`. [Web MVC 스타터](https://repo.maven.apache.org/maven2/org/springframework/boot/spring-boot-starter-webmvc/4.2.1/spring-boot-starter-webmvc-4.2.1.pom)는 4.2.1이다.|
|내장 서블릿 컨테이너|Tomcat 11.0.30|**11.0.30 / Servlet 6.1**|[Boot 4.2.1 요구사항](https://github.com/spring-projects/spring-boot/blob/v4.2.1/documentation/spring-boot-docs/src/docs/antora/modules/ROOT/pages/system-requirements.adoc)과 Boot BOM의 `tomcat.version`.|
|Spring Data JPA|4.2.1|**4.2.1**|[Data BOM 2026.1.1](https://repo.maven.apache.org/maven2/org/springframework/data/spring-data-bom/2026.1.1/spring-data-bom-2026.1.1.pom)에서 확인. [JPA 스타터](https://repo.maven.apache.org/maven2/org/springframework/boot/spring-boot-starter-data-jpa/4.2.1/spring-boot-starter-data-jpa-4.2.1.pom)와 버전 숫자가 같은 것은 별도 모듈의 결과다.|
|ORM·영속성 표준|7.4.18.Final / 3.2.0|**Hibernate ORM 7.4.18.Final / Jakarta Persistence 3.2.0**|[Hibernate 7.4 호환표](https://hibernate.org/orm/releases/7.4/)는 Java 25, Boot 4.2, Persistence 3.2를 포함한다. [실제 POM](https://repo.maven.apache.org/maven2/org/hibernate/orm/hibernate-core/7.4.18.Final/hibernate-core-7.4.18.Final.pom)도 대조했다.|
|Gradle Wrapper·Kotlin DSL|9.9.4 (12월 10일)|**9.9.4, 조건부**|[공식 최신 안정판](https://services.gradle.org/versions/current) · [보안 수정](https://docs.gradle.org/9.9.4/release-notes.html) · [호환표](https://docs.gradle.org/9.9.4/userguide/compatibility.html). DSL은 별도 버전을 설치하지 않는다. 아래의 KGP 지원 범위 차이를 반드시 읽는다.|
|의존성 관리|1.1.7|**`io.spring.dependency-management` 1.1.7**|[Boot 플러그인 POM](https://repo.maven.apache.org/maven2/org/springframework/boot/spring-boot-gradle-plugin/4.2.1/spring-boot-gradle-plugin-4.2.1.pom)과 [BOM 적용 방식](https://docs.spring.io/spring-boot/gradle-plugin/managing-dependencies.html). 관리 대상은 개별 강제 버전 대신 이 경로 하나로 정렬한다.|

### 함께 고정하는 라이브러리

다음은 Boot BOM이 관리하는 버전이다. 비교 열은 제작자가 Maven Central에 게시한 모듈별 목록에서 정식 버전을 확인한 값이다. `latest`·`release` 문자열만 보지 않고 RC·M·Beta·CR·스냅샷을 제외했다. `Final`은 정식판이다. 변경되는 링크는 **확인일의 판단 근거**이며 이후 자동 갱신 지시가 아니다.

|역할 / 공식 배포 목록|최신 안정판|선정|도입 시점|
|---|---|---|---|
|[Jackson Kotlin 모듈](https://repo.maven.apache.org/maven2/tools/jackson/module/jackson-module-kotlin/maven-metadata.xml)|3.3.1|**3.1.9**, `tools.jackson.module`|P0. [관리 라인의 모듈](https://repo.maven.apache.org/maven2/tools/jackson/module/jackson-module-kotlin/3.1.9/jackson-module-kotlin-3.1.9.pom)을 사용한다. JSON 왕복과 null 입력부터 검증한다.|
|[HikariCP](https://repo.maven.apache.org/maven2/com/zaxxer/HikariCP/maven-metadata.xml) · [pgJDBC](https://repo.maven.apache.org/maven2/org/postgresql/postgresql/maven-metadata.xml)|7.1.0 / 42.7.15|**7.1.0 / 42.7.15**|P0. PostgreSQL 서버 버전과 드라이버를 혼동하지 않는다.|
|[JUnit Jupiter](https://repo.maven.apache.org/maven2/org/junit/jupiter/junit-jupiter/maven-metadata.xml) · [Testcontainers](https://repo.maven.apache.org/maven2/org/testcontainers/testcontainers/maven-metadata.xml)|6.1.3 / 2.0.5|**6.1.3 / 2.0.5**|P0. 기존 JUnit 5 후보 대신 Boot 조합을 따른다.|
|[Micrometer core](https://repo.maven.apache.org/maven2/io/micrometer/micrometer-core/maven-metadata.xml) · [java21](https://repo.maven.apache.org/maven2/io/micrometer/micrometer-java21/maven-metadata.xml)|1.18.1|**1.18.1**|기본 지표는 Boot Actuator 4.2.1. 가상 스레드 비교 시 `micrometer-java21`을 대조군에도 동일하게 적용한다.|
|[kotlinx-coroutines-core](https://repo.maven.apache.org/maven2/org/jetbrains/kotlinx/kotlinx-coroutines-core/maven-metadata.xml)|1.11.0|**1.11.0**, 실험 K만|1.12.0-rc01은 제외. [해당 태그 소스](https://github.com/Kotlin/kotlinx.coroutines/blob/1.11.0/kotlinx-coroutines-core/jvm/src/future/Future.kt)를 기준으로 Future 취소를 검토한다. P0와 MVC 서비스에는 넣지 않는다.|

## 2. 상호 호환성 판정

1. **JVM: 문서상 충족.** Boot 4.2.1의 Java 범위는 17~27, Gradle은 8.14 이상 8.x 또는 9.x다. [Gradle 매트릭스](https://docs.gradle.org/9.9.4/userguide/compatibility.html)는 9.1.0부터 Java 25 도구 체인과 Gradle 실행을 지원한다. [Kotlin 2.3부터 Java 25 바이트코드 생성](https://kotlinlang.org/docs/whatsnew23.html)이 가능하다. Gradle 데몬·도구 체인·테스트·실행 JDK를 25로, Kotlin JVM 대상과 Java 대상도 25로 일치시킨다. 배포판의 실제 패치까지 캡처한다.
2. **Spring: 배포 BOM 일치.** Boot의 `spring-framework.version`과 `spring-data-bom.version`을 읽고 중첩 BOM의 MVC·JPA 모듈까지 대조했다. [Spring Initializr의 Kotlin 버전 선택](https://github.com/spring-io/start.spring.io/blob/a6ee3a3/start-site/src/main/java/io/spring/start/site/extension/code/kotlin/ManagedDependenciesKotlinVersionResolver.java)도 관리되는 `kotlin-reflect`를 우선한다. [Boot의 Kotlin 지원](https://docs.spring.io/spring-boot/reference/features/kotlin.html)은 Gradle 플러그인 버전에 따른 정렬을 설명한다. 따라서 KGP만 2.5.0으로 바꾸는 것도 단순 문법 교체가 아니다.
3. **Gradle과 KGP: 양쪽의 완전 지원을 단정할 수 없다.** [JetBrains 표](https://kotlinlang.org/docs/gradle-configure-project.html)의 완전 지원 범위는 KGP 2.4.21에서 7.6.3~9.7.0, 2.5.0에서 8.14~9.8.1이다. Java 25와 Boot까지 고려하면 전자의 공통 범위는 9.1.0~9.7.0이다. 반면 Gradle 9.9.4 쪽 테스트 범위에는 Kotlin 2.4.21이 들어간다. 이는 JetBrains의 상한 확대를 의미하지 않는다.
4. **선택 이유: 보안 패치 우선(단, 스파이크 탈출구 명시).** Gradle 9.9.4는 Kotlin DSL과 관련된 보안 수정을 포함한다. [Gradle 보안 유지 방침](https://docs.gradle.org/9.9.4/userguide/securing_build_tool.html)상 과거 마이너에 같은 수정이 제공된다고 가정하지 않으므로 우선 9.9.4로 검증한다. 다만 0단계 S01 기술 스파이크에서 실제 빌드·플러그인 호환 블로커가 4시간 이상 해소되지 않을 경우 아래 **명시적 Fallback 조건**에 따라 공식 호환 안정 조합으로 전환한다. 9.9.4의 내장 Kotlin 2.4.21·DSL 언어 수준 2.2와 앱 KGP 2.4.21은 **별개**다. `build.gradle.kts`에서 앱과 똑같은 언어 기능을 가정하지 않는다.
5. **JPA: 버전별 설정을 구분한다.** [Kotlin 2.3.20의 변경](https://kotlinlang.org/docs/whatsnew2320.html#improved-jpa-support-in-the-kotlin-plugin-jpa-plugin) 이후 Gradle `plugin.jpa`가 JPA용 `no-arg`와 `all-open`을 함께 적용한다. 과거의 별도 JPA `allOpen` 목록을 복제하지 않는다. [Spring 플러그인](https://kotlinlang.org/docs/all-open-plugin.html)은 Spring 빈용으로 함께 사용한다. `jakarta.persistence`를 사용하고 프록시와 실제 쿼리 수를 시험한다.

## 3. 실제 착수 시 통과해야 할 관문

|시점|통과 조건|실패 시 및 Fallback 조건|
|---|---|---|
|0단계 S01 · 빌드 도구|각 공식 배포·보안 공지 재확인, Wrapper 배포 체크섬 확인. 빈 캐시에서 플러그인 해석·Kotlin DSL 컴파일·테스트 실행·패키징. JVM 대상과 실제 해석된 런타임/테스트 의존성 목록을 표와 비교한다.|KGP 경고·오류를 보존하고 경고를 끄지 않는다. 우선 호환표와 보안 패치를 모두 충족하는 신규 KGP/Wrapper 조합을 확인한다. **명시적 Fallback**: S01에서 **4시간 이상** 빌드·KGP/Gradle 플러그인·JPA(Hibernate 7 / `plugin.jpa`) 호환 블로커가 해소되지 않으면 ① 공식 호환표가 검증한 안정 버전 조합(Spring Boot / Gradle / KGP 안정 라인)으로 전환하거나, ② JPA+JDBC 혼용 마찰이 원인일 때 **Spring JDBC(`JdbcClient`) 단일화**로 전환한다(근거·로그·변경 축을 본 ADR에 기록).|
|0단계 S02 · M1-4 · 런타임|MVC JSON 변환(`tools.jackson.*`), JPA 생성자·프록시·지연 조회, 실제 PostgreSQL에서 JPA와 JDBC 동시 롤백(`SAVEPOINT` 미사용, `entityManager.flush()` 규약), 테스트 발견 수 확인. Spring이 만든 빈의 프록시 경계를 증명한다.|실패 항목을 분리한다. 실제 DB 실패를 인메모리 DB 통과로 대체하지 않는다. JPA와 JDBC 공유 트랜잭션·프록시 마찰이 **4시간 이상** 해결되지 않으면 위 Fallback 조건에 따라 **Spring JDBC(`JdbcClient`) 단일화**로 전환하고 M1 이후를 진행한다.|
|P1-2 M8 · 모델 변경|JDK·실행기·실제 스레드 종류·클라이언트 및 DB 한도 기록. R06의 롤백과 E06의 미상 전송 회귀를 먼저 통과한다.|다른 모델은 실험 전용으로 격리하고 P를 유지한다.|

버전을 바꿀 때에는 **변경 이유 → 원래 의존성 그래프 → 한 축만 변경 → 동일 회귀 결과**를 남긴다. 보안 업데이트가 필요하면 성능 실험보다 먼저 적용하고 기준점도 다시 측정한다. Kotlin 2.5.0의 학습은 관리 버전이 올라오거나 구체적인 수정이 필요할 때 별도 비교한다.

## 4. S01 빌드 관문 결과 · 2026-12-20

**판정: 통과. Fallback을 쓰지 않고 1절의 조합을 유지한다.** 환경은 macOS ARM64, Docker 29.7.2, Temurin 25.0.5.1+2다.

|확인|결과|
|---|---|
|빈 `GRADLE_USER_HOME`에서 `clean build`|플러그인 해석·DSL 컴파일·테스트 3건·패키징 통과|
|Gradle 9.9.4와 KGP 2.4.21|이 빌드에서 호환성·사용 중단 경고 없음. JetBrains의 완전 지원 범위(9.7.0까지) 밖이라는 사실은 그대로다.|
|Wrapper|배포 ZIP과 `gradle-wrapper.jar`의 SHA-256이 공식 값과 일치. ZIP 체크섬은 `gradle-wrapper.properties`에 고정|
|JVM 대상|클래스 파일 major 69(Java 25). Gradle 데몬도 25로 고정|
|해석된 의존성|Spring Framework·Data JPA·Hibernate·Tomcat·HikariCP·pgJDBC·Jackson Kotlin·JUnit·Testcontainers 모두 1절과 일치|
|패키징한 JAR|PostgreSQL에 연결해 Flyway 적용 후 기동. DB가 없으면 연결 거부로 종료 코드 1|
|GitHub 보안 공지(12월 20일 조회)|Gradle 9.9.4는 12월 10일 공개된 critical·high 2건의 수정판. **Jackson databind 3.1.9는 medium 2건(CVE-2026-142546, CVE-2026-150521)의 영향 범위**이며 3.1.10에서 수정됐다. 둘 다 다형성 타입 처리 문제이고 현재 코드는 이를 쓰지 않는다. 개별 강제 버전을 넣지 않고 Boot의 다음 패치를 기다리되, **M1-4에서 JSON API를 만들기 전에 관리 버전을 다시 확인한다.**|

이번에 추가로 정한 값: **PostgreSQL 18.7**(`postgres:18.7-alpine`), **Flyway 12.11.0**(Boot BOM 관리), 기본 패키지 `io.github.byuntil.epoch`.

재현: JDK 25를 `JAVA_HOME`으로 지정하고 Docker를 켠 뒤 `./gradlew clean build`. 검사는 `StackGateTest`에 있다.
