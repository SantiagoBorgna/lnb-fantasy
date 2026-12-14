package com.fantasy.lnb.feature.admin;

import com.fantasy.lnb.feature.admin.dto.AdminQuintetosResponseDto;
import com.fantasy.lnb.feature.admin.dto.JugadorQuintetoDto;
import com.fantasy.lnb.feature.estadisticas.EstadisticaPartido;
import com.fantasy.lnb.feature.estadisticas.EstadisticaPartidoRepository;
import com.fantasy.lnb.feature.mercado.JugadorReal;
import com.fantasy.lnb.feature.mercado.PosicionJugador;
import com.fantasy.lnb.feature.jornada.Jornada;
import com.fantasy.lnb.feature.plantel.PlantelJornada;
import com.fantasy.lnb.feature.plantel.PlantelJornadaRepository;
import com.fantasy.lnb.feature.usuario.EquipoVirtual;
import com.fantasy.lnb.feature.usuario.EquipoVirtualRepository;
import com.fantasy.lnb.feature.usuario.Usuario;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AdminQuintetosServiceTest {

    private final PlantelJornadaRepository plantelRepo = mock(PlantelJornadaRepository.class);
    private final EstadisticaPartidoRepository estadisticaRepo = mock(EstadisticaPartidoRepository.class);
    private final EquipoVirtualRepository equipoVirtualRepo = mock(EquipoVirtualRepository.class);
    private final AdminQuintetosService service =
            new AdminQuintetosService(plantelRepo, estadisticaRepo, equipoVirtualRepo);

    @Test
    void incluyeLosDatosDeContactoDelUsuarioGanador() {
        Usuario usuario = Usuario.builder().id(42L).email("ganador@mail.com").nombreDisplay("Emiliano Rosell").build();
        PlantelJornada plantel = PlantelJornada.builder()
                .usuario(usuario)
                .jornada(Jornada.builder().id(1L).build())
                .puntajeObtenidoFecha(165.63)
                .build();
        when(plantelRepo.findFirstByJornada_IdAndTorneoIsNullOrderByPuntajeObtenidoFechaDesc(1L))
                .thenReturn(Optional.of(plantel));
        when(equipoVirtualRepo.findByUsuario_Id(42L))
                .thenReturn(Optional.of(EquipoVirtual.builder().nombre("Iroquai").build()));
        when(estadisticaRepo.findByJornada_Id(1L)).thenReturn(List.of());

        AdminQuintetosResponseDto respuesta = service.getQuintetosPorJornada(1L);

        assertEquals("Iroquai", respuesta.getNombreUsuarioGanador());
        assertEquals(42L, respuesta.getUsuarioIdGanador());
        assertEquals("ganador@mail.com", respuesta.getEmailUsuarioGanador());
        assertEquals("Emiliano Rosell", respuesta.getNombreDisplayUsuarioGanador());
        assertEquals(165.63, respuesta.getPuntajeUsuarioGanador());
    }

    @Test
    void quintetoPrecioValoracionEligeMejorPuntosPorPrecioPorPosicion() {
        JugadorReal baseCaro = jugador(1L, PosicionJugador.BASE, 20.0);
        JugadorReal baseBarato = jugador(2L, PosicionJugador.BASE, 5.0);
        JugadorReal pivot = jugador(3L, PosicionJugador.PIVOT, 10.0);
        JugadorReal pivotNegativo = jugador(4L, PosicionJugador.PIVOT, 1.0);
        JugadorReal desconocido = jugador(5L, PosicionJugador.DESCONOCIDO, 1.0);
        when(plantelRepo.findFirstByJornada_IdAndTorneoIsNullOrderByPuntajeObtenidoFechaDesc(1L))
                .thenReturn(Optional.empty());
        when(estadisticaRepo.findByJornada_Id(1L)).thenReturn(List.of(
                stat(baseCaro, 40.0),     // 2.0 pts/precio
                stat(baseBarato, 15.0),   // 3.0
                stat(pivot, 15.0),        // 1.5
                stat(pivotNegativo, -3.0),
                stat(desconocido, 30.0)));

        AdminQuintetosResponseDto respuesta = service.getQuintetosPorJornada(1L);

        List<JugadorQuintetoDto> quinteto = respuesta.getQuintetoPrecioValoracion();
        assertEquals(2, quinteto.size());
        assertEquals(2L, quinteto.get(0).getId());
        assertEquals(15.0, quinteto.get(0).getPuntosFantasy());
        assertEquals(3.0, quinteto.get(0).getPuntosPorPrecio());
        assertEquals(3L, quinteto.get(1).getId());
        assertEquals(30.0, respuesta.getPuntajeQuintetoPrecioValoracion());
        assertEquals(15.0, respuesta.getCostoQuintetoPrecioValoracion());
    }

    private static JugadorReal jugador(Long id, PosicionJugador pos, Double precio) {
        return JugadorReal.builder().id(id).nombreCompleto("J" + id).posicion(pos).valorMercadoActual(precio).build();
    }

    private static EstadisticaPartido stat(JugadorReal jr, Double puntaje) {
        return EstadisticaPartido.builder().jugadorReal(jr).puntajeFantasyCalculado(puntaje).build();
    }

    @Test
    void sinPlantelesNoHayDatosDeGanador() {
        when(plantelRepo.findFirstByJornada_IdAndTorneoIsNullOrderByPuntajeObtenidoFechaDesc(1L))
                .thenReturn(Optional.empty());
        when(estadisticaRepo.findByJornada_Id(1L)).thenReturn(List.of());

        AdminQuintetosResponseDto respuesta = service.getQuintetosPorJornada(1L);

        assertEquals("N/A", respuesta.getNombreUsuarioGanador());
        assertNull(respuesta.getUsuarioIdGanador());
        assertNull(respuesta.getEmailUsuarioGanador());
    }
}
