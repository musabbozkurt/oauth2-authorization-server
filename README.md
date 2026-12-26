## OAuth2 Authorization Server with Spring Boot and Java

#### Versions (single sources)

- Java: `<java.version>` in `pom.xml`. CI reads it through `.github/actions/setup-java`. The Dockerfile image tags and
  `JAVA_HOME` path, and `projectJDK` in `.github/qodana.yaml`, follow it and are bumped by
  `docs/scripts/update-versions.sh java`.
- Spring Boot: `<parent>` in `pom.xml` (auto-updated by the dependency-update workflow).

#### Prerequisites

- The Java version from `pom.xml` should be installed -->
  `export JAVA_HOME=$(/usr/libexec/java_home -v "$(sed -n 's:.*<java.version>\(.*\)</java.version>.*:\1:p' pom.xml | head -1)")`
- Maven should be installed
- Docker should be installed
- Postman can be installed

#### How to Run and Test

- Run the following commands to set environment variables for AI model API keys
    - ```bash
        export OPENAI_API_KEY=your_api_key_here
        export DEEPSEEK_API_KEY=your_api_key_here
        export ANTHROPIC_API_KEY=your_api_key_here      # Optional
        export GOOGLE_GENAI_API_KEY=your_api_key_here   # Optional
        aws login                                       # Optional, enables Amazon Ergo on Bedrock (/api/ergo)
        ```
    - Amazon Ergo is optional: without AWS credentials the app starts normally and `/api/ergo/*` returns `503`.
      Credentials are picked up from `spring.ai.bedrock.aws.access-key/secret-key`, `AWS_ACCESS_KEY_ID`/
      `AWS_SECRET_ACCESS_KEY`, or `~/.aws` (`aws login`). Region defaults to `us-east-2` (`AWS_REGION`), model to
      `us.amazon.ergo-1.0` (`AMAZON_ERGO_MODEL`).
- ```bash
    cd oauth2-authorization-server
    
    # Run tests on the host (requires Docker for Testcontainers)
    mvn clean verify
    
    # Build and start the application together with all infrastructure services
    docker compose --profile start_application up -d --build
    
    # Start only infrastructure services (Redis, MariaDB, LDAP, Ollama, etc.)
    docker compose up -d
    
    # For local development without Docker (requires infrastructure services running via docker compose up -d)
    ./mvnw spring-boot:run   # or: mvn spring-boot:run
  ```

- Import the followings to test in Postman
    - [OAuth2 Authorization Server.postman_collection.json](docs/postman/OAuth2%20Authorization%20Server.postman_collection.json)
    - [OAuth2 Authorization Server.postman_environment.json](docs/postman/OAuth2%20Authorization%20Server.postman_environment.json)
- Swagger: http://localhost:9000/swagger-ui/index.html
    - Click `Authorize` and enter the following credentials
    - `client_id`: `client`
    - `client_secret`: `secret`
    - Use one of the following default values to log in http://localhost:9000/login
        - username: `Developer` password: `password`
        - username: `Admin` password: `password`
        - username: `User` password: `password`
- Actuator: http://localhost:9000/actuator/
- Database credentials
    - `url`: `jdbc:mariadb://localhost:3306/oauth2_authorization_server`
    - `username`: `mb_test`
    - `password`: `test`
- Redis
    - `host`: `localhost`
    - `port`: `6379`
- Redis Insight: http://localhost:5540/
    - Click `Add Redis database`
    - `Connection URL` --> `redis://default@host.docker.internal:6379`
    - Click `Add Database`
    - ![img.png](docs/Redis_Insight_Connection_Details.png)
- Ollama
    - http://localhost:3000/ sign up for an account for local environment
    - Search for `mxbai-embed-large` and download it if it does not exist
    - Search for `mistral` and download it if it does not exist
    - Search for `deepseek-r1:7b` and download it if it does not exist
- Grafana UI
    - http://localhost:3001/
    - username: `admin`
    - password: `admin`

#### Post-Quantum (PQ) Token Flow (optional)

An opt-in flow that issues ML-DSA (FIPS 204) signed access tokens through a separate grant type
`custom_password_pqc`. It is **off by default** and does not change the existing flows.

- Enable: `pqc.enabled=true` (optional `pqc.algorithm=ML-DSA-65`, `pqc.key-directory=./keys`,
  `pqc.jwks-path=/oauth2/pqc/jwks`)
- Allow a client: add `custom_password_pqc` to the client's authorization grant types
- Token:
  `curl -u client:secret -d grant_type=custom_password_pqc -d username=User -d password=password http://localhost:9000/oauth2/token`
- Public key (JWK Set, RFC 9964): http://localhost:9000/oauth2/pqc/jwks
- When building with AOT or a native image, `pqc.enabled` is evaluated at build time, so set it before building.
- Details, design and limits: [docs/pqc/README.md](docs/pqc/README.md)

#### Debugging Spring Boot Tests in IntelliJ IDEA

1. Run one of the below commands in the terminal
    - `mvn test -Dmaven.surefire.debug`
    - If port 5005 is already in use, you can specify a custom port
        - `mvn test -Dmaven.surefire.debug="-Xdebug -Xrunjdwp:transport=dt_socket,server=y,suspend=y,address=8000"`
2. Open IntelliJ IDEA
3. Go to `Run > Attach to Process` (or use shortcut)
    - Windows/Linux: `Ctrl + Alt + 5`
    - Mac: `Cmd + Alt + 5`
4. Select the Java process running your tests
5. The test will pause until you connect your debugger. Once connected, you can use breakpoints and step through your
   code.

#### SonarQube test method names

The Maven SonarQube scanner ignores `java:S100` for Java files under `src/test`, allowing descriptive test method
names with underscores while retaining the rule for production code. Other rules still apply to tests.

SonarQube for IntelliJ does not read this exclusion from `pom.xml`. For connected mode, configure the same **Ignore
Issues on Multiple Criteria** exclusion on the SonarQube server (rule `java:S100`, file pattern
`src/test/**/*.java`) and synchronize the IDE binding.

For a centralized standalone IDE setting without source annotations, open **Settings > Tools > SonarQube for IDE
Rules**, find `java:S100` ("Method names should comply with a naming convention"), uncheck it, and apply. Reanalyze
files to refresh existing issues. This IDE-wide setting disables the rule for both tests and production code in all
standalone projects; the Maven scanner retains its test-only exclusion.

#### How to Run and Test with CDC (Class Data Sharing)

- The Java version from `pom.xml` (or newer) should be installed
- Run `./mvnw clean install` or`./mvnw clean install -Paot` or `./mvnw -Paot package` command to build the application
  with AOT
- Run `docker-compose up -d` command to run necessary services
- Run `docker build -t oauth2-authorization-server -f DockerfileForAOTCache .` command to build the image
- Run `docker run -d --restart=always -p 9000:9000 oauth2-authorization-server:latest` command to run the image

#### How to Run and Test Native Image with GraalVM

- The GraalVM edition of the Java version from `pom.xml` should be installed
- Run `docker-compose up -d` command to run necessary services
- Run `./mvnw -Pnative native:compile` or `./mvnw -Pnative native:compile -DskipTests` command to build the native image
- Run `./target/oauth2-authorization-server` command to run the native image
- Install [Grype](https://github.com/anchore/grype) (OPTIONAL)
    - Run `native-image-inspect ./target/oauth2-authorization-server-0.0.1 | grype -v` command to scan vulnerabilities
- Run `native-image-inspect ./target/oauth2-authorization-server-0.0.1 >output.json` command and open `output.json` or
  visit http://localhost:9000/actuator/sbom/native-image to inspect all libraries, methods etc. used in the native image
- Run `open ./target/oauth2-authorization-server-build-report.html` to see build report
- Use Swagger UI to test the application

#### Spring Boot with CRaC (Coordinated Restore at Checkpoint) by Creating Ready to Restore Container Image.

- **Warning:** for real projects make sure to not leak sensitive data in CRaC files since they contain a snapshot of the
  memory of the running JVM instance.
- **Checkpoint**
    - Run
      on [demand checkpoint/restore of a running application](https://docs.spring.io/spring-framework/reference/6.1/integration/checkpoint-restore.html#_on_demand_checkpointrestore_of_a_running_application)
      with: `./docs/scripts/checkpoint.sh`
    - Run
      an [automatic checkpoint/restore at startup](https://docs.spring.io/spring-framework/reference/6.1/integration/checkpoint-restore.html#_automatic_checkpointrestore_at_startup)
      with: `./docs/scripts/checkpointOnRefresh.sh`
- **Restore**
    - Restore the application with: `./docs/scripts/restore.sh`
- Use Swagger UI to test the application

#### Docker Compose image versions

- Check pinned image tags in `docker-compose.yml`:
    - Linux / macOS / Git Bash: `./docs/scripts/check-compose-image-updates.sh`
    - Windows: `.\docs\scripts\check-compose-image-updates.cmd`
    - Preview upgrades: `./docs/scripts/check-compose-image-updates.sh --dry-run`
    - Apply OUTDATED bumps: `./docs/scripts/check-compose-image-updates.sh --apply`
- CI runs the read-only check on every pipeline; automated Maven + Compose upgrades run via
  `.github/workflows/dependency-update.yml`.

#### How to Run and Test AI Models Locally with Docker Desktop Model Runner

- Requires: Docker Desktop 4.40 and later
- Run `docker-compose up -d` command to run necessary services
- Run `docker model pull ai/gemma3:4B-Q4_K_M` command to pull the model
    - Run `docker model run ai/gemma3:4B-Q4_K_M` command to run the model to test it from the command line (OPTIONAL)
- `Docker Desktop` --> `Settings` --> `Features in development` --> `Beta features` --> `Enable Docker Model Runner` -->
  `Enable host-side TCP support` --> `Apply & Restart`
    - ![Docker_Desktop_Enable_Host_Side_TCP_Support.png](docs/Docker_Desktop_Enable_Host_Side_TCP_Support.png)
- Run `mvn test` or `mvn clean install` or `mvn clean package` or `./mvnw clean install` command to run all the tests
- Run `mvn spring-boot:run` command to run the application
- Use Swagger UI to test the application

#### Dependency Version Management

Dependency versions are managed via
the [Maven Versions Plugin](https://www.mojohaus.org/versions/versions-maven-plugin/) and a `version-rules.xml` filter
that excludes alpha/beta/RC/SNAPSHOT releases.

**Local — using the helper script:**

```bash
./docs/scripts/update-versions.sh check           # Show all outdated versions (parent + props + deps + plugins)
./docs/scripts/update-versions.sh update          # Auto-update everything and review with: git diff pom.xml
./docs/scripts/update-versions.sh update-props    # Update only <properties> versions (safest)
./docs/scripts/update-versions.sh update-parent   # Update only spring-boot-starter-parent
./docs/scripts/update-versions.sh revert          # Revert pom.xml from backup
```

**CI/CD — automated PR creation:**

The [MB Dependency Version Update](.github/workflows/dependency-update.yml) workflow runs every Monday (and on-demand),
checks for updates, verifies the build compiles, and creates a PR automatically.

#### References

- [Spring Boot 3 Tutorial Security OAuth2 Spring Authorization Server Save login data to a database](https://www.youtube.com/watch?v=rVAqh-VDw2o)
- [Spring Boot LDAP Authentication from scratch with Spring Security and LDAP Server](https://www.youtube.com/watch?v=figTvA-MAZA)
- [BCryptPasswordEncoderTests](https://github.com/spring-projects/spring-security/blob/main/crypto/src/test/java/org/springframework/security/crypto/bcrypt/BCryptPasswordEncoderTests.java)
- [Efficient Containers with Spring Boot 3, Java 21 and CDS (SpringOne 2024)](https://www.youtube.com/watch?v=h5tL8DCOjLI)
    - https://medium.com/ekino-france/a-comprehensive-guide-to-using-class-data-sharing-cds-with-spring-boot-1ee8e6e9b2a6
    - https://bell-sw.com/blog/how-to-use-cds-with-spring-boot-applications/
    - ![Comparing_GraalVM_CRaC_CDC.png](docs/Comparing_GraalVM_CRaC_CDC.png)
- [Getting started with Spring Boot AOT + GraalVM Native Images](https://www.youtube.com/watch?v=FjRBHKUP-NA)
    - ![Spring_Boot_AOT_and_GraalVM_Native_Images.png](docs/Spring_Boot_AOT_and_GraalVM_Native_Images.png)
    - [Master Spring Data AOT in IntelliJ IDEA](https://blog.jetbrains.com/idea/2025/11/spring-data-aot/)
- [Welcome, GraalVM for JDK 24!🚀](https://medium.com/graalvm/welcome-graalvm-for-jdk-24-7c829fe98ea1)
- [A vulnerability scanner for container images and filesystems Grype](https://github.com/anchore/grype)
- [Introduction to Project CRaC: Enhancing Runtime Efficiency in Java & Spring Development](https://www.youtube.com/watch?v=sVXUx_Y4hRU)
- [Model Context Protocol (MCP)](https://modelcontextprotocol.io/introduction)
    - [MCP Server Boot Starter](https://docs.spring.io/spring-ai/reference/api/mcp/mcp-server-boot-starter-docs.html)
    - [Model Context Protocol (MCP) Explained: How to Give AI Access to Your Files, Web Searches & More](https://www.youtube.com/watch?v=nNLshWCoe0o)
    - ![Why_MCP_What_is_MCP_How_Does_MCP_Work.png](docs/Why_MCP_What_is_MCP_How_Does_MCP_Work.png)
- [Ollama Installation with Docker Compose](https://geshan.com.np/blog/2025/02/ollama-docker-compose/)
    - [Ollama Chat](https://docs.spring.io/spring-ai/reference/api/chat/ollama-chat.html)
- [A Guide to Spring AI Advisors](https://www.baeldung.com/spring-ai-advisors)
- [Testing LLM Responses Using Spring AI Evaluators](https://www.baeldung.com/spring-ai-testing-ai-evaluators)
- [Vector Databases](https://docs.spring.io/spring-ai/reference/api/vectordbs.html)
- [Java + RAG: Create an AI-Powered Financial Advisor using Spring AI 💡](https://www.youtube.com/watch?v=6Pgmr7xMjiY)
    - [Retrieval Augmented Generation (RAG)](https://docs.spring.io/spring-ai/reference/api/retrieval-augmented-generation.html)
    - ![What_is_Retrieval_Augmented_Generation_(RAG)_What_is_Not_RAG.png](docs/What_is_Retrieval_Augmented_Generation_%28RAG%29_What_is_Not_RAG.png)
- [Run AI Models Locally: Zero API Keys, Zero Fees with Docker Desktop Model Runner](https://www.youtube.com/watch?v=6E6JFLMHcoQ)
    - [Docker Model Runner](https://docs.docker.com/desktop/features/model-runner/)
- [Spring AI 2.0 M1 with Spring Boot 4 Integration](https://www.youtube.com/watch?v=daPwd4DnEfA)
- [A Step-by-Step Guide for Installing and Using AppMap for Java](https://appmap.io/blog/2021/09/07/mapping-java-applications-tutorial/)
    - [AppMap Maven plugin](https://appmap.io/docs/reference/appmap-maven-plugin)
    - [AppMap: Free AI Architect IntelliJ Plugin](https://plugins.jetbrains.com/plugin/16701-appmap-free-ai-architect)
