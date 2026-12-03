# Contributing

Follow the [project setup](../README.md#build-from-source) and use the pinned pnpm version and Maven Wrapper. The [test commands](../README.md#tests-and-ci) cover the frontend, PostgreSQL and the isolated browser environments.

Keep pull requests focused. Describe the affected workflow and how to verify the change. For API changes, check [the OpenAPI contract](../docs/openapi.json) and the [access matrix](../docs/security.md#authorization-matrix). Add a new numbered Flyway migration for schema changes to an existing installation.

Use synthetic data and omit credentials, session cookies, account emails, and traces containing private data from pull requests and test evidence. Follow the [Code of Conduct](CODE_OF_CONDUCT.md).
