# Development and publishing guide

## 1. Install and run (macOS)

If you already have Java, Maven and PostgreSQL installed, skip the relevant commands. Otherwise use Homebrew:

```bash
brew install openjdk@21 maven postgresql@16 jq
export JAVA_HOME="$(brew --prefix openjdk@21)/libexec/openjdk.jdk/Contents/Home"
export PATH="$JAVA_HOME/bin:$(brew --prefix postgresql@16)/bin:$PATH"
java -version
mvn -version
brew services start postgresql@16
psql postgres
```

Run the database creation statements in README.md (then `\q` to leave psql). If the role or database already exists, use the existing local database instead. In IntelliJ IDEA, open the directory containing `pom.xml`, select JDK 21, reload Maven, and set the DB environment variables in the Spring Boot run configuration. Alternatively use the terminal commands in README.md.

## 2. Verify before publishing

- Run `mvn clean verify`. Read the test results and fix failures before publishing a green-build claim.
- Start the server and manually exercise every API with the README examples.
- Repeat the same idempotency key; confirm the payment ID stays the same and there are exactly two capture ledger entries.
- Use a changed amount with the same key; verify HTTP 409.
- Refund part of a payment twice with the same key; verify the refunded amount changes only once.
- Try to over-refund a payment; verify HTTP 409.
- Reconcile a complete report, then deliberately change an amount and observe a mismatch.
- Run concurrency tests against PostgreSQL, not just H2, before reporting performance or duplicate counts on a resume.

## 3. Publish on GitHub

Create a new empty repository at https://github.com/new named `PayFlow`. Set visibility to Public if you want recruiters to view it. Do not initialize with a README, gitignore or license, because the source already has a README and gitignore.

Open Terminal in the extracted `payflow` folder (where `pom.xml` and `README.md` are located):

```bash
git init
git branch -M main
git add .
git status
git diff --cached --stat
git commit -m "Add merchant payments backend"
git remote add origin https://github.com/ShivanshBhushan/PayFlow.git
git push -u origin main
```

Replace the username/repository if your GitHub account differs. Use GitHub CLI authentication (`gh auth login`) or your Git credential manager/personal access token if prompted; a normal GitHub account password is not accepted for Git over HTTPS. Never commit tokens. If Git asks for identity, set `git config user.name "Shivansh Bhushan"` and `git config user.email "YOUR_GITHUB_VERIFIED_OR_NOREPLY_EMAIL"` before committing.

GitHub automatically displays the root `README.md` below the repository file list. You do not need to paste it into a separate page. Check the Actions tab for build results. Pin the repository on your profile after you have verified it. Add the actual public repository URL next to PayFlow in your resume, not a guessed link before publishing.

## 4. Make the project your own through actual development

The supplied source is a starter implementation. Review the code, run it, and make meaningful changes you understand. Suggested next tasks:

1. Add a payment state machine with provider failure/timeout simulation.
2. Replace development schema updates with Flyway migrations, and add indexes after checking query plans.
3. Add a PostgreSQL integration-test profile or Testcontainers only if you want to use Docker. A local PostgreSQL instance works without Docker.
4. Add API authentication and merchant-level authorization.
5. Add a scheduled reconciliation job with date ranges and persisted reconciliation results.
6. Write a small load test, document the environment, and record only actual results.

Commit changes as you make them. Do not backdate commits or invent implementation results. Describe your role accurately (including assistance if relevant or required). Never upload employer code, customer data, or company credentials.

## 5. Interview topics to prepare

- Why is a unique index alone not the whole idempotency design?
- Why lock the merchant row for capture and payment row for refunds?
- What is the trade-off between pessimistic and optimistic locking?
- Why can an external provider not be atomically committed with a local database transaction?
- How does the ledger remain balanced when a refund is processed?
- How would you handle currency precision, retries, webhooks, and out-of-order events in a real gateway?
- How would you remove the merchant-row bottleneck for high-volume merchants?

Only after you can answer these with your own code and test results should you describe them as your implementation on a resume.
