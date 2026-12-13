package com.fantasy.lnb.scraper;

import com.fantasy.lnb.feature.equipo.EquipoRealRepository;
import com.fantasy.lnb.feature.jornada.EstadoJornada;
import com.fantasy.lnb.feature.jornada.EstadoPartido;
import com.fantasy.lnb.feature.jornada.Jornada;
import com.fantasy.lnb.feature.jornada.JornadaRepository;
import com.fantasy.lnb.feature.jornada.Partido;
import com.fantasy.lnb.feature.jornada.PartidoRepository;
import com.fantasy.lnb.feature.plantel.MotorPuntuacionPlantel;
import com.fantasy.lnb.feature.plantel.PlantelJornadaRepository;
import com.fantasy.lnb.feature.plantel.PuntuacionService;
import com.fantasy.lnb.scraper.dto.JugadorStatsDto;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

@Slf4j
@Component
@RequiredArgsConstructor
public class ScraperCronJob {

        private final ScraperService scraperService;
        private final JornadaRepository jornadaRepo;
        private final EquipoRealRepository equipoRepo;
        private final PartidoRepository partidoRepo;
        private final PlantelJornadaRepository plantelJornadaRepo;
        private final MotorPuntuacionPlantel motorPuntuacionPlantel;
        private final PuntuacionService puntuacionService;

        // Desde cuánto después del inicio se mira si la página ya dice "Finalizado"
        private static final Duration INICIO_CONTROL_FINALIZADO = Duration.ofHours(2);

        /**
         * Corre cada media hora (a las en punto y a las y media).
         * Carga dos tipos de partidos:
         * - Los PROGRAMADOS que empezaron hace más de INICIO_CONTROL_FINALIZADO y
         * cuya página ya dice "Finalizado". Así las estadísticas entran poco
         * después del final, sin esperar las 3 h.
         * - Los FINALIZADOS (3 h después del inicio, ver
         * JornadaService.cerrarPartidosVencidos), diga o no "Finalizado" la página:
         * es el respaldo por si GES nunca lo marca terminado.
         * Si GES todavía no publicó el acta, el partido queda como estaba y se
         * reintenta en la próxima pasada. Los puntajes parciales se recalculan
         * solo en las jornadas donde se cargó algún partido o marcador.
         *
         * Flujo:
         * 1. Verifica que haya una jornada EN_JUEGO (si no, no hace nada)
         * 2. Itera sobre los partidos configurados para esa jornada
         * 3. Scraping → aplicar regla de fixture asimétrico → persistir
         */
        @Scheduled(cron = "0 0,30 * * * *")
        @Transactional
        public void procesarPartidosDeJornadaActiva() {
                log.info("[CRON] Iniciando scraper de jornada activa...");

                // Jornadas cuyos puntajes hay que recalcular al terminar
                Set<Long> jornadasARecalcular = new LinkedHashSet<>();

                // Partidos FINALIZADOS no procesados, más los que todavía figuran
                // PROGRAMADOS pero la página ya muestra terminados
                List<Partido> pendientes = new ArrayList<>(partidoRepo
                                .findByEstadoAndEstadisticasProcesadasFalseOrderByFechaHoraAsc(EstadoPartido.FINALIZADO));
                pendientes.addAll(terminadosSegunGes(LocalDateTime.now()));

                if (pendientes.isEmpty()) {
                        log.info("[CRON] No hay partidos pendientes de procesar.");
                } else {
                        log.info("[CRON] Partidos pendientes: {}", pendientes.size());

                        for (Partido partido : pendientes) {
                                try {
                                        procesarPartido(partido);
                                        // Solo se recalcula la jornada si se cargó algo: un partido
                                        // sin acta publicada no cambia ningún puntaje. Y cada jornada
                                        // por separado: un partido trabado de una jornada vieja no
                                        // frena los puntajes en vivo de la actual.
                                        jornadasARecalcular.add(partido.getJornada().getId());
                                } catch (Exception e) {
                                        log.error("[CRON] Error procesando partido {}: {}",
                                                        partido.getGesHash(), e.getMessage(), e);
                                }
                        }
                }

                // Partidos ya procesados a los que les quedó el marcador sin cargar
                jornadasARecalcular.addAll(completarMarcadoresFaltantes());

                // Una vez procesados los partidos pendientes, recalculamos toda la fecha
                for (Long jornadaId : jornadasARecalcular) {
                        log.info("[CRON] Actualizando puntajes parciales en vivo para la Jornada {}...", jornadaId);
                        // Le pasamos "false" para indicarle que es un cálculo parcial, no el cierre
                        // definitivo
                        puntuacionService.calcularPuntajesDeJornada(jornadaId, false);
                }
        }

        /**
         * Partidos todavía PROGRAMADOS (no pasaron las 3 h que los pasan a
         * FINALIZADO) que empezaron hace más de INICIO_CONTROL_FINALIZADO y cuya
         * página ya los muestra terminados. Antes de ese tiempo no se consulta la
         * LNB: un partido dura unas 2 h y casi seguro sigue en juego.
         */
        private List<Partido> terminadosSegunGes(LocalDateTime ahora) {
                LocalDateTime empezaronAntesDe = ahora.minus(INICIO_CONTROL_FINALIZADO);
                List<Partido> terminados = new ArrayList<>();

                for (Partido partido : partidoRepo.findByEstado(EstadoPartido.PROGRAMADO)) {
                        if (partido.getFechaHora() == null || partido.getFechaHora().isAfter(empezaronAntesDe)
                                        || partido.getGesUrl() == null) {
                                continue;
                        }

                        if (figuraFinalizado(partido)) {
                                log.info("[CRON] La LNB ya muestra Finalizado: {} vs {}",
                                                partido.getEquipoLocal().getSigla(),
                                                partido.getEquipoVisitante().getSigla());
                                terminados.add(partido);
                        } else {
                                log.info("[CRON] Todavía no figura Finalizado: {} vs {} (inicio {})",
                                                partido.getEquipoLocal().getSigla(),
                                                partido.getEquipoVisitante().getSigla(),
                                                partido.getFechaHora());
                        }
                }

                return terminados;
        }

        /** Separado para poder reemplazarlo en los tests sin salir a la LNB. */
        boolean figuraFinalizado(Partido partido) {
                return MarcadorParser.partidoFinalizado(partido.getGesUrl());
        }

        /**
         * Reintenta el marcador de los partidos que quedaron PROCESADOS sin
         * resultado (el scraper del marcador estaba roto cuando se procesaron).
         * El puntaje del DT sale de ese resultado, así que mientras falte los
         * DTs de esos equipos no suman.
         *
         * @return ids de las jornadas con algún marcador completado, que hay
         *         que recalcular
         */
        private Set<Long> completarMarcadoresFaltantes() {
                Set<Long> jornadas = new LinkedHashSet<>();

                for (Partido partido : partidoRepo.findByEstadoSinMarcador(EstadoPartido.PROCESADO)) {
                        try {
                                Optional<MarcadorParser.ResultadoPartido> marcador = MarcadorParser
                                                .extraerMarcador(partido.getGesUrl());

                                if (marcador.isEmpty()) {
                                        log.warn("[CRON] Sigue sin poder obtenerse el marcador de {}",
                                                        partido.getGesUrl());
                                        continue;
                                }

                                partido.setPuntosLocal(marcador.get().puntosLocal());
                                partido.setPuntosVisitante(marcador.get().puntosVisitante());
                                partidoRepo.save(partido);
                                jornadas.add(partido.getJornada().getId());

                                log.info("[CRON] Marcador completado: {} {} - {} {}",
                                                partido.getEquipoLocal().getSigla(), partido.getPuntosLocal(),
                                                partido.getPuntosVisitante(), partido.getEquipoVisitante().getSigla());
                        } catch (Exception e) {
                                log.error("[CRON] Error completando el marcador de {}: {}",
                                                partido.getGesHash(), e.getMessage(), e);
                        }
                }

                return jornadas;
        }

        public void procesarPartido(Partido partido) {
                // 1. Extraer marcador
                Optional<MarcadorParser.ResultadoPartido> marcador = MarcadorParser
                                .extraerMarcador(partido.getGesUrl());

                // Sin marcador no se sabe quién ganó, así que no se puede dar el bonus de
                // victoria a los jugadores ni calcular el DT. Se corta antes de persistir
                // nada: el partido queda FINALIZADO y el próximo cron lo reintenta.
                if (marcador.isEmpty()) {
                        throw new IllegalStateException(
                                        "No se pudo obtener el marcador de " + partido.getGesUrl());
                }

                boolean equipoLocalGano = marcador.get().localGano();

                // Persistir resultado en la entidad Partido
                partido.setPuntosLocal(marcador.get().puntosLocal());
                partido.setPuntosVisitante(marcador.get().puntosVisitante());

                // 2. Extraer estadísticas de jugadores
                List<JugadorStatsDto> dtos = scraperService
                                .extraerEstadisticasDePartido(partido.getGesUrl());

                // Un acta vacía es GES sin publicar todavía o un error de conexión (el
                // scraper lo loguea y devuelve lista vacía). Si se marcara PROCESADO, el
                // partido quedaría para siempre sin estadísticas: se corta antes y el
                // próximo ciclo lo reintenta.
                if (dtos.isEmpty()) {
                        throw new IllegalStateException(
                                        "No se obtuvieron estadísticas de " + partido.getGesUrl());
                }

                // 3. Persistir estadísticas (método ya existente)
                scraperService.persistirEstadisticas(
                                dtos,
                                partido.getGesHash(),
                                partido.getFechaHora(),
                                partido.getEquipoLocal().getId(),
                                partido.getEquipoVisitante().getId(),
                                equipoLocalGano,
                                partido.getJornada());

                // 4. Los puntos del DT no se calculan acá: PuntuacionService los deriva del
                // marcador que quedó persistido en el Partido.

                // 5. Marcar partido como procesado
                partido.setEstadisticasProcesadas(true);
                partido.setEstado(EstadoPartido.PROCESADO);
                partidoRepo.save(partido);

                log.info("[CRON] Partido procesado: {} {} - {} {}",
                                partido.getEquipoLocal().getSigla(), partido.getPuntosLocal(),
                                partido.getPuntosVisitante(), partido.getEquipoVisitante().getSigla());
        }

        /**
         * Configuración manual de los partidos de la jornada activa.
         *
         * IMPORTANTE: Estos valores se actualizan manualmente antes de cada jornada
         * hasta que implementemos el scraper de fixture en una iteración futura.
         * Los IDs de equipos deben coincidir con los de la tabla equipo_real en BD.
         */
        private List<PartidoConfig> obtenerPartidosDeJornadaActual() {
                return List.of(
                                new PartidoConfig(
                                                "YybUoJvn64Jz4tY986BMmQ==", // gesPartidoId
                                                "https://www.laliganacional.com.ar/laliga/partido/estadisticas/YybUoJvn64Jz4tY986BMmQ==", // url
                                                LocalDateTime.of(2026, 4, 21, 21, 0), // fechaPartido
                                                1L, // equipoLocalId
                                                3L, // equipoVisitanteId
                                                false, // equipoLocalGano
                                                "San Lorenzo vs Quimsa" // descripcion
                                )
                // Agregar más partidos de la jornada aquí:
                // new PartidoConfig(...)
                );
        }

        /**
         * Record inmutable para configurar cada partido a scrapear.
         * Reemplaza los parámetros sueltos del Módulo 1.
         */
        record PartidoConfig(
                        String gesPartidoId,
                        String url,
                        LocalDateTime fechaPartido,
                        Long equipoLocalId,
                        Long equipoVisitanteId,
                        boolean equipoLocalGano,
                        String descripcion) {
        }

        private void calcularPuntajeDt(
                        Partido partido,
                        MarcadorParser.ResultadoPartido marcador) {

                // Buscar todos los planteles que tienen como DT a alguien
                // del equipo local o visitante en la jornada activa
                Jornada jornada = partido.getJornada();

                plantelJornadaRepo
                                .findAllByJornadaIdWithJugadores(jornada.getId())
                                .forEach(plantel -> {
                                        if (plantel.getDt() == null)
                                                return;

                                        Long equipoDtId = plantel.getDt().getEquipoReal().getId();
                                        Long localId = partido.getEquipoLocal().getId();
                                        Long visitanteId = partido.getEquipoVisitante().getId();

                                        if (!equipoDtId.equals(localId) &&
                                                        !equipoDtId.equals(visitanteId))
                                                return;

                                        // Calcular puntaje según diferencia
                                        boolean dtGano = equipoDtId.equals(localId)
                                                        ? marcador.localGano()
                                                        : !marcador.localGano();

                                        double puntajeDt = motorPuntuacionPlantel
                                                        .calcularPuntajeDt(
                                                                        dtGano ? marcador.puntosLocal()
                                                                                        : marcador.puntosVisitante(),
                                                                        dtGano ? marcador.puntosVisitante()
                                                                                        : marcador.puntosLocal());

                                        // Sumar al puntaje de la jornada del plantel
                                        plantel.setPuntajeObtenidoFecha(
                                                        plantel.getPuntajeObtenidoFecha() + puntajeDt);
                                        plantelJornadaRepo.save(plantel);

                                        log.info("[DT] {} → {:.2f} pts (equipo {} | diferencia {})",
                                                        plantel.getDt().getNombreCompleto(),
                                                        puntajeDt,
                                                        plantel.getDt().getEquipoReal().getSigla(),
                                                        marcador.diferencia());
                                });
        }
}