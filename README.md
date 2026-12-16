# Sexto Hombre Fantasy - Backend

Este es el repositorio del backend (API REST) para **Sexto Hombre Fantasy**, el motor que gestiona la lógica de juego, usuarios, torneos y mercado.

## 🚀 Tecnologías y Arquitectura

El sistema está desarrollado en Java usando el ecosistema de Spring, diseñado para ser robusto y escalable:

- **Java & Spring Boot**: Framework principal para la API REST.
- **Spring Security & OAuth2**: Autenticación segura mediante Google y JWT (JSON Web Tokens).
- **Spring Data JPA & Hibernate**: ORM para la gestión y persistencia de datos.
- **MySQL**: Base de datos relacional principal.
- **Lombok**: Para reducir el código repetitivo en las entidades y DTOs.
- **Arquitectura Hexagonal / Feature-Based**: Código organizado por dominios de negocio (usuarios, mercado, torneo, showdown, etc.) para mantener bajo acoplamiento.

## 📦 Estructura del Proyecto

El código fuente se encuentra en `/src/main/java/com/fantasy/lnb/`:
- `/core`: Configuraciones globales de seguridad, excepciones, JWT y utilidades.
- `/feature`: Módulos de negocio separados de forma independiente:
  - `auth`: Autenticación, registro y OAuth2.
  - `usuario`: Gestión de perfiles y onboarding.
  - `jugador`: Entidades e información estática de los jugadores de la LNB.
  - `mercado`: Lógica de traspasos, presupuestos y validación de reglas de mercado.
  - `torneo`: Gestión de ligas privadas, salas de draft y uniones.
  - `showdown`: Lógica para los enfrentamientos diarios (Modo Estadio).

## 🛠️ Instalación y Uso Local

1. Clonar el repositorio.
2. Tener instalado **Java 21+** y **Maven**.
3. Configurar una base de datos PostgreSQL en modo local.
4. Crear el archivo `src/main/resources/application.properties` (o pasarlo por variables de entorno) con las credenciales de la base de datos, las claves secretas de Google OAuth2 y la semilla JWT.
5. Ejecutar la aplicación:
   ```bash
   mvn spring-boot:run
   ```

## 🌐 Despliegue

La aplicación está contenerizada o preparada para ser desplegada en plataformas como **Railway** o **Render**. Es fundamental configurar correctamente todas las variables de entorno de producción (`SPRING_DATASOURCE_URL`, `JWT_SECRET`, claves VAPID para notificaciones push, etc.) en el entorno de despliegue.
