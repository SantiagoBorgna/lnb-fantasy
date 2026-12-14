package com.fantasy.lnb.feature.admin;

import com.fantasy.lnb.feature.admin.dto.AdminQuintetosResponseDto;
import com.fantasy.lnb.feature.admin.dto.JugadorQuintetoDto;
import com.fantasy.lnb.feature.estadisticas.EstadisticaPartido;
import com.fantasy.lnb.feature.estadisticas.EstadisticaPartidoRepository;
import com.fantasy.lnb.feature.mercado.JugadorReal;
import com.fantasy.lnb.feature.mercado.PosicionJugador;
import com.fantasy.lnb.feature.plantel.PlantelJornada;
import com.fantasy.lnb.feature.plantel.PlantelJornadaRepository;
import com.fantasy.lnb.feature.plantel.JugadorPlantel;
import com.fantasy.lnb.feature.usuario.EquipoVirtual;
import com.fantasy.lnb.feature.usuario.EquipoVirtualRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AdminQuintetosService {

    private final PlantelJornadaRepository plantelJornadaRepo;
    private final EstadisticaPartidoRepository estadisticaRepo;
    private final EquipoVirtualRepository equipoVirtualRepo;

    public AdminQuintetosResponseDto getQuintetosPorJornada(Long jornadaId) {
        // Obtenemos estadisticas de la jornada
        List<EstadisticaPartido> estadisticasJornada = estadisticaRepo.findByJornada_Id(jornadaId);
        Map<Long, EstadisticaPartido> statsMap = estadisticasJornada.stream()
                .filter(e -> e.getJugadorReal() != null)
                .collect(Collectors.toMap(e -> e.getJugadorReal().getId(), e -> e, (e1, e2) -> e1));

        // 1. Mejor Quinteto de Usuario
        Optional<PlantelJornada> mejorPlantelOpt = plantelJornadaRepo
                .findFirstByJornada_IdAndTorneoIsNullOrderByPuntajeObtenidoFechaDesc(jornadaId);

        String nombreUsuario = "N/A";
        Long usuarioId = null;
        String emailUsuario = null;
        String nombreDisplayUsuario = null;
        Double puntajeUsuario = 0.0;
        List<JugadorQuintetoDto> mejorQuintetoUsuario = new ArrayList<>();

        if (mejorPlantelOpt.isPresent()) {
            PlantelJornada mejorPlantel = mejorPlantelOpt.get();
            Optional<EquipoVirtual> equipoOpt = equipoVirtualRepo.findByUsuario_Id(mejorPlantel.getUsuario().getId());
            nombreUsuario = equipoOpt.map(EquipoVirtual::getNombre).orElse(mejorPlantel.getUsuario().getNombreDisplay());
            usuarioId = mejorPlantel.getUsuario().getId();
            emailUsuario = mejorPlantel.getUsuario().getEmail();
            nombreDisplayUsuario = mejorPlantel.getUsuario().getNombreDisplay();
            puntajeUsuario = mejorPlantel.getPuntajeObtenidoFecha() != null ? mejorPlantel.getPuntajeObtenidoFecha() : 0.0;

            mejorQuintetoUsuario = mejorPlantel.getTitulares().stream()
                    .map(pj -> {
                        EstadisticaPartido stat = statsMap.get(pj.getJugadorReal().getId());
                        Double puntos = stat != null && stat.getPuntajeFantasyCalculado() != null ? stat.getPuntajeFantasyCalculado() : 0.0;
                        boolean esCapitan = pj.getRol() == com.fantasy.lnb.feature.plantel.RolPlantel.CAPITAN;
                        if (esCapitan) {
                            puntos *= 1.5;
                        }
                        return JugadorQuintetoDto.desde(pj.getJugadorReal(), puntos, esCapitan);
                    })
                    .collect(Collectors.toList());
        }

        // 2. Quinteto Ideal Teórico
        // Agrupar por posición y obtener el mejor de cada posición
        Map<PosicionJugador, Optional<EstadisticaPartido>> mejoresPorPosicion = estadisticasJornada.stream()
                .filter(e -> e.getPuntajeFantasyCalculado() != null && e.getJugadorReal() != null)
                .collect(Collectors.groupingBy(
                        e -> e.getJugadorReal().getPosicion(),
                        Collectors.maxBy(Comparator.comparing(EstadisticaPartido::getPuntajeFantasyCalculado))
                ));

        List<JugadorQuintetoDto> quintetoIdealTeorico = new ArrayList<>();
        Double puntajeTotalIdeal = 0.0;
        EstadisticaPartido capitanIdeal = null;

        for (PosicionJugador pos : PosicionJugador.values()) {
            if (pos == PosicionJugador.DESCONOCIDO) continue; // Ignorar posición desconocida
            
            Optional<EstadisticaPartido> mejorEnPosOpt = mejoresPorPosicion.getOrDefault(pos, Optional.empty());
            if (mejorEnPosOpt.isPresent()) {
                EstadisticaPartido mejorEnPos = mejorEnPosOpt.get();
                if (capitanIdeal == null || mejorEnPos.getPuntajeFantasyCalculado() > capitanIdeal.getPuntajeFantasyCalculado()) {
                    capitanIdeal = mejorEnPos;
                }
            }
        }

        for (PosicionJugador pos : PosicionJugador.values()) {
            if (pos == PosicionJugador.DESCONOCIDO) continue; // Ignorar posición desconocida
            
            Optional<EstadisticaPartido> mejorEnPosOpt = mejoresPorPosicion.getOrDefault(pos, Optional.empty());
            if (mejorEnPosOpt.isPresent()) {
                EstadisticaPartido mejorEnPos = mejorEnPosOpt.get();
                boolean esCapitan = mejorEnPos.equals(capitanIdeal);
                Double puntos = mejorEnPos.getPuntajeFantasyCalculado();
                if (esCapitan) {
                    puntos = puntos * 1.5;
                }
                
                puntajeTotalIdeal += puntos;

                quintetoIdealTeorico.add(JugadorQuintetoDto.desde(mejorEnPos.getJugadorReal(), puntos, esCapitan));
            }
        }

        // 3. Quinteto Precio/Valoración
        List<JugadorQuintetoDto> quintetoPrecioValoracion = armarQuintetoPrecioValoracion(estadisticasJornada);
        double puntajePrecioValoracion = quintetoPrecioValoracion.stream()
                .mapToDouble(JugadorQuintetoDto::getPuntosFantasy).sum();
        double costoPrecioValoracion = quintetoPrecioValoracion.stream()
                .mapToDouble(JugadorQuintetoDto::getPrecio).sum();

        return AdminQuintetosResponseDto.builder()
                .nombreUsuarioGanador(nombreUsuario)
                .usuarioIdGanador(usuarioId)
                .emailUsuarioGanador(emailUsuario)
                .nombreDisplayUsuarioGanador(nombreDisplayUsuario)
                .puntajeUsuarioGanador(puntajeUsuario)
                .mejorQuintetoUsuario(mejorQuintetoUsuario)
                .puntajeQuintetoIdeal(puntajeTotalIdeal)
                .quintetoIdealTeorico(quintetoIdealTeorico)
                .puntajeQuintetoPrecioValoracion(puntajePrecioValoracion)
                .costoQuintetoPrecioValoracion(costoPrecioValoracion)
                .quintetoPrecioValoracion(quintetoPrecioValoracion)
                .build();
    }

    /**
     * Para cada posición elige al jugador con más puntos fantasy por unidad de
     * precio en la jornada. Usa el precio de mercado actual: no se guarda el
     * historial de precios por jornada. Solo entran jugadores con puntaje y
     * precio positivos. Sin capitán: el quinteto mide eficiencia, no techo.
     */
    private List<JugadorQuintetoDto> armarQuintetoPrecioValoracion(List<EstadisticaPartido> estadisticas) {
        Map<PosicionJugador, JugadorQuintetoDto> mejorPorPosicion = new EnumMap<>(PosicionJugador.class);
        for (EstadisticaPartido e : estadisticas) {
            JugadorReal jr = e.getJugadorReal();
            if (jr == null || e.getPuntajeFantasyCalculado() == null) continue;
            Double precio = jr.getValorMercadoActual();
            double puntos = e.getPuntajeFantasyCalculado();
            if (jr.getPosicion() == null || jr.getPosicion() == PosicionJugador.DESCONOCIDO) continue;
            if (precio == null || precio <= 0 || puntos <= 0) continue;

            double ratio = puntos / precio;
            JugadorQuintetoDto actual = mejorPorPosicion.get(jr.getPosicion());
            if (actual == null || ratio > actual.getPuntosPorPrecio()
                    || (ratio == actual.getPuntosPorPrecio() && puntos > actual.getPuntosFantasy())) {
                JugadorQuintetoDto dto = JugadorQuintetoDto.desde(jr, puntos, false);
                dto.setPrecio(precio);
                dto.setPuntosPorPrecio(ratio);
                mejorPorPosicion.put(jr.getPosicion(), dto);
            }
        }

        List<JugadorQuintetoDto> quinteto = new ArrayList<>();
        for (PosicionJugador pos : PosicionJugador.values()) {
            JugadorQuintetoDto dto = mejorPorPosicion.get(pos);
            if (dto != null) quinteto.add(dto);
        }
        return quinteto;
    }
}
