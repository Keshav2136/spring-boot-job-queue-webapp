# Spring Boot Job Queue API

![Java](https://img.shields.io/badge/Java-ED8B00?style=for-the-badge&logo=openjdk&logoColor=white) ![Spring Boot](https://img.shields.io/badge/Spring%20Boot-6DB33F?style=for-the-badge&logo=springboot&logoColor=white)

A Spring Boot REST API project demonstrating a background job queue — submitting jobs through an API and processing them asynchronously instead of blocking the request thread.

## 🛠️ Tech Stack
- Java
- Spring Boot
- Maven
- REST APIs

## 📦 Project Archive
The full source code is provided in `spring-boot-job-queue-api.zip` in this repository. Download and unzip it to explore or run the project.

## 🚀 Getting Started

### Prerequisites
- JDK (use the version specified in `pom.xml`)
- Maven, or use the Maven wrapper (`./mvnw`) if included in the archive

### 1. Unzip the project
```bash
unzip spring-boot-job-queue-api.zip
cd spring-boot-job-queue-api
```
If the extracted folder has a different name, `cd` into that folder (the one containing `pom.xml`).

### 2. Run the tests
```bash
mvn test
```
Or with the Maven wrapper: `./mvnw test`

### 3. Run the application
```bash
mvn spring-boot:run
```
Or with the Maven wrapper: `./mvnw spring-boot:run`

### 4. Port
The application runs on port **8080** by default:

```
http://localhost:8080
```
To use a different port, set `server.port` in `src/main/resources/application.properties`, for example `server.port=8081`, then restart the application.

## 👤 Author
**Keshav Sharma** — Software Engineer
- GitHub: https://github.com/Keshav2136
- Portfolio: https://developer.fluxiondynamic.com
- LinkedIn: https://www.linkedin.com/in/keshav2136
