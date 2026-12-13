package com.fantasy.lnb.scraper;

import com.fantasy.lnb.feature.equipo.EquipoReal;
import com.fantasy.lnb.feature.equipo.EquipoRealRepository;
import com.fantasy.lnb.feature.jornada.EstadoPartido;
import com.fantasy.lnb.feature.jornada.Jornada;
import com.fantasy.lnb.feature.jornada.JornadaRepository;
import com.fantasy.lnb.feature.jornada.Partido;
import com.fantasy.lnb.feature.jornada.PartidoRepository;
import com.fantasy.lnb.feature.plantel.MotorPuntuacionPlantel;
import com.fantasy.lnb.feature.plantel.PlantelJornadaRepository;
import com.fantasy.lnb.feature.plantel.PuntuacionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ScraperCronJobTest {

    private final Jornada jornadaVieja = Jornada.builder().id(5L).numero(5).build();
    private final Jornada jornadaActual = Jornada.builder().id(6L).numero(6).build();

    private PartidoRepository partidoRepo;
    private PuntuacionService puntuacionService;
    private ScraperCronJob cronJob;

    @BeforeEach
    void setUp() {
        partidoRepo = mock(PartidoRepository.class);
        puntuacionService = mock(PuntuacionService.class);

        // procesarPartido sale a leer GES: acá solo importa qué jornadas se recalculan
        cronJob = spy(new ScraperCronJob(mock(ScraperService.class), mock(JornadaRepository.class),
                mock(EquipoRealRepository.class), partidoRepo, mock(PlantelJornadaRepository.class),
                mock(MotorPuntuacionPlantel.class), puntuacionService));
        doNothing().when(cronJob).procesarPartido(any());
    }

    @Test
    void unPartidoTrabadoDeUnaJornadaViejaNoFrenaLosPuntajesDeLaActual() {
        when(partidoRepo.findByEstadoAndEstadisticasProcesadasFalseOrderByFechaHoraAsc(EstadoPartido.FINALIZADO))
                .thenReturn(List.of(partido(jornadaVieja), partido(jornadaActual)));

        cronJob.procesarPartidosDeJornadaActiva();

        verify(puntuacionService).calcularPuntajesDeJornada(5L, false);
        verify(puntuacionService).calcularPuntajesDeJornada(6L, false);
    }

    @Test
    void variosPendientesDeUnaJornadaLaRecalculanUnaSolaVez() {
        when(partidoRepo.findByEstadoAndEstadisticasProcesadasFalseOrderByFechaHoraAsc(EstadoPartido.FINALIZADO))
                .thenReturn(List.of(partido(jornadaActual), partido(jornadaActual)));

        cronJob.procesarPartidosDeJornadaActiva();

        verify(puntuacionService, times(1)).calcularPuntajesDeJornada(6L, false);
    }

    @Test
    void unPartidoSinActaPublicadaNoRecalculaLaJornada() {
        Partido sinActa = partido(jornadaVieja);
        when(partidoRepo.findByEstadoAndEstadisticasProcesadasFalseOrderByFechaHoraAsc(EstadoPartido.FINALIZADO))
                .thenReturn(List.of(sinActa, partido(jornadaActual)));
        doThrow(new IllegalStateException("acta vacía")).when(cronJob).procesarPartido(sinActa);

        cronJob.procesarPartidosDeJornadaActiva();

        verify(puntuacionService, never()).calcularPuntajesDeJornada(5L, false);
        verify(puntuacionService).calcularPuntajesDeJornada(6L, false);
    }

    @Test
    void unProgramadoQueLaLnbYaMuestraFinalizadoSeCargaSinEsperarLas3Horas() {
        Partido terminado = programado(LocalDateTime.now().minusHours(2).minusMinutes(10));
        when(partidoRepo.findByEstado(EstadoPartido.PROGRAMADO)).thenReturn(List.of(terminado));
        doReturn(true).when(cronJob).figuraFinalizado(terminado);

        cronJob.procesarPartidosDeJornadaActiva();

        verify(cronJob).procesarPartido(terminado);
        verify(puntuacionService).calcularPuntajesDeJornada(6L, false);
    }

    @Test
    void unProgramadoQueTodaviaSeJuegaNoSeCarga() {
        Partido enJuego = programado(LocalDateTime.now().minusHours(2).minusMinutes(10));
        when(partidoRepo.findByEstado(EstadoPartido.PROGRAMADO)).thenReturn(List.of(enJuego));
        doReturn(false).when(cronJob).figuraFinalizado(enJuego);

        cronJob.procesarPartidosDeJornadaActiva();

        verify(cronJob, never()).procesarPartido(any());
        verify(puntuacionService, never()).calcularPuntajesDeJornada(anyLong(), anyBoolean());
    }

    @Test
    void antesDeLas2HorasDelInicioNiSeConsultaLaLnb() {
        Partido recienEmpezado = programado(LocalDateTime.now().minusHours(1).minusMinutes(50));
        Partido futuro = programado(LocalDateTime.now().plusDays(1));
        when(partidoRepo.findByEstado(EstadoPartido.PROGRAMADO)).thenReturn(List.of(recienEmpezado, futuro));

        cronJob.procesarPartidosDeJornadaActiva();

        verify(cronJob, never()).figuraFinalizado(any());
        verify(cronJob, never()).procesarPartido(any());
    }

    private Partido programado(LocalDateTime inicio) {
        return Partido.builder().jornada(jornadaActual).estado(EstadoPartido.PROGRAMADO).fechaHora(inicio)
                .gesUrl("https://www.laliganacional.com.ar/laliga/partido/ID/a-vs-b")
                .equipoLocal(EquipoReal.builder().sigla("LOC").build())
                .equipoVisitante(EquipoReal.builder().sigla("VIS").build())
                .build();
    }

    private Partido partido(Jornada jornada) {
        return Partido.builder().jornada(jornada).estado(EstadoPartido.FINALIZADO).build();
    }
}
