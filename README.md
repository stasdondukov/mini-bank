# Mini Bank

Java 21, Maven 3.9.9, PostgreSQL 17. Команды ниже для PowerShell 7.

## Запуск

```powershell
$env:BANK_DB_PASSWORD = Read-Host 'Пароль локальной БД' -MaskInput
docker compose up -d --wait
mvn -q compile dependency:copy-dependencies '-DincludeScope=runtime'
java -cp 'target/classes;target/dependency/*' bank.Main --jdbc list
java -cp 'target/classes;target/dependency/*' bank.Main --jpa list
```

Для существующего тома вводи пароль, заданный при первом запуске. Переводы выполняются в режиме `--jdbc`.

## Тесты

Модульные тесты запускаются командой `mvn test`. Для интеграционных тестов используй отдельное окно PowerShell и отдельную БД.

```powershell
$env:BANK_DB_PORT = '55433'
$env:BANK_DB_NAME = 'bank_test'
$env:BANK_DB_PASSWORD = Read-Host 'Пароль тестовой БД' -MaskInput
docker compose -p mini-bank-test up -d --wait
$env:BANK_TEST_DB_URL = 'jdbc:postgresql://127.0.0.1:55433/bank_test'
$env:BANK_TEST_DB_USER = 'bank'
$env:BANK_TEST_DB_PASSWORD = $env:BANK_DB_PASSWORD
$env:BANK_JDBC_TESTS = 'true'
mvn test
docker compose -p mini-bank-test down
```

Каждый интеграционный тест создаёт и удаляет собственную схему.

## Схема

[`schema.sql`](src/main/resources/db/schema.sql) создаёт `accounts` со счетами и `transactions` с журналом операций. Суммы хранятся в `NUMERIC(19,2)`, история закрытых счетов сохраняется.

Этапы 1–8 охватывают PostgreSQL, схему, JDBC, операции со счетами, атомарный перевод, журнал, JPA и интеграционные тесты.
