/**
 * Sexto Hombre Fantasy — planilla de precio / valoración / pts fantasy por equipo.
 *
 * Instalación (una sola vez):
 *   1. Crear un Google Sheet vacío.
 *   2. Extensiones → Apps Script, borrar lo que haya, pegar este archivo y guardar.
 *   3. Elegir la función `instalar` y tocar "Ejecutar" (pide permisos la primera vez).
 *      Crea las dos hojas, carga la última jornada finalizada y deja programada
 *      una revisión diaria: cuando termina una jornada nueva, la planilla se actualiza sola.
 *
 * También queda un menú "Fantasy" en la planilla para actualizar a mano.
 */

const LIGAS = [
  {
    hoja: 'LNB precio/valoracion/pts fantasy',
    nombre: 'Liga Nacional',
    api: 'https://lnb-fantasy-production.up.railway.app/api',
  },
  {
    hoja: 'LAB precio/valoracion/pts fantasy',
    nombre: 'Liga Argentina',
    api: 'https://lnb-fantasy-la-prod-production.up.railway.app/api',
  },
];

const ENCABEZADOS = [
  'Jugador', 'Pos', 'Precio',
  'Valoración jornada', 'Valoración promedio',
  'Pts fantasy jornada', 'Pts fantasy promedio',
  'Pts fantasy prom / precio',
];
const COLUMNAS = ENCABEZADOS.length;

const POSICIONES = { BASE: 'B', ESCOLTA: 'E', ALERO: 'A', ALA_PIVOT: 'AP', PIVOT: 'P' };

// ── Menú y triggers ──────────────────────────────────────────────────────────

function onOpen() {
  SpreadsheetApp.getUi()
    .createMenu('Fantasy')
    .addItem('Actualizar ahora (última jornada finalizada)', 'actualizarForzado')
    .addToUi();
}

function instalar() {
  ScriptApp.getProjectTriggers()
    .filter((t) => t.getHandlerFunction() === 'actualizarSiHayJornadaNueva')
    .forEach((t) => ScriptApp.deleteTrigger(t));
  ScriptApp.newTrigger('actualizarSiHayJornadaNueva').timeBased().everyDays(1).atHour(9).create();
  actualizarForzado();
}

/** Trigger diario: solo reescribe una liga si hay una jornada finalizada que no cargó todavía. */
function actualizarSiHayJornadaNueva() {
  actualizar_(false);
}

function actualizarForzado() {
  actualizar_(true);
}

// ── Lógica principal ─────────────────────────────────────────────────────────

function actualizar_(forzar) {
  const props = PropertiesService.getScriptProperties();
  const errores = [];

  LIGAS.forEach((liga) => {
    try {
      const jornada = ultimaJornadaFinalizada_(liga);
      if (!jornada) return;

      const clave = 'ultimaJornada:' + liga.hoja;
      if (!forzar && props.getProperty(clave) === String(jornada.id)) return;

      const filas = getJson_(liga.api + '/jornadas/' + jornada.id + '/estadisticas-jugadores');
      escribirHoja_(liga, jornada, filas);
      props.setProperty(clave, String(jornada.id));
    } catch (e) {
      errores.push(liga.nombre + ': ' + e.message);
    }
  });

  if (errores.length) throw new Error(errores.join('\n'));
}

function ultimaJornadaFinalizada_(liga) {
  const jornadas = getJson_(liga.api + '/jornadas');
  return jornadas
    .filter((j) => j.estado === 'FINALIZADA')
    .sort((a, b) => b.numero - a.numero)[0];
}

function getJson_(url) {
  const resp = UrlFetchApp.fetch(url, { muteHttpExceptions: true });
  if (resp.getResponseCode() !== 200) {
    throw new Error('HTTP ' + resp.getResponseCode() + ' en ' + url);
  }
  return JSON.parse(resp.getContentText());
}

// ── Armado de la hoja ────────────────────────────────────────────────────────

function escribirHoja_(liga, jornada, filas) {
  const ss = SpreadsheetApp.getActiveSpreadsheet();
  const hoja = ss.getSheetByName(liga.hoja) || ss.insertSheet(liga.hoja);
  hoja.clear();
  hoja.getRange(1, 1, hoja.getMaxRows(), hoja.getMaxColumns()).breakApart();

  // Fuera los jugadores dados de baja, salvo que hayan jugado esta jornada
  const visibles = filas.filter((f) => f.estado !== 'BAJA' || f.puntosFantasyJornada !== null);

  const equipos = {};
  visibles.forEach((f) => {
    (equipos[f.equipoNombre] = equipos[f.equipoNombre] || []).push(f);
  });
  const nombresEquipos = Object.keys(equipos).sort();

  const valores = [];
  const bloques = []; // { fila, cantidad, equipo } para dar formato después

  valores.push(fila_([liga.nombre + ' — Jornada ' + jornada.numero]));
  valores.push(fila_(['Actualizado: ' + Utilities.formatDate(new Date(), 'America/Argentina/Buenos_Aires', 'dd/MM/yyyy HH:mm')
    + '  ·  Precio actual del mercado; promedios hasta la jornada ' + jornada.numero
    + '; celdas vacías = no jugó la jornada.']));
  valores.push(fila_([]));

  nombresEquipos.forEach((nombre) => {
    const jugadores = equipos[nombre].sort(
      (a, b) => (b.puntosFantasyPromedio || 0) - (a.puntosFantasyPromedio || 0));
    const inicio = valores.length + 1;

    valores.push(fila_([nombre + ' (' + jugadores[0].equipoSigla + ')']));
    valores.push(ENCABEZADOS.slice());
    jugadores.forEach((j) => {
      valores.push([
        j.nombreCompleto,
        POSICIONES[j.posicion] || j.posicion || '',
        num_(j.precio),
        num_(j.valoracionJornada),
        num_(j.valoracionPromedio),
        num_(j.puntosFantasyJornada),
        num_(j.puntosFantasyPromedio),
        j.precio && j.puntosFantasyPromedio !== null ? j.puntosFantasyPromedio / j.precio : '',
      ]);
    });
    valores.push(fila_([]));

    bloques.push({ fila: inicio, cantidad: jugadores.length, equipo: jugadores[0] });
  });

  hoja.getRange(1, 1, valores.length, COLUMNAS).setValues(valores);
  darFormato_(hoja, bloques, valores.length);
}

function darFormato_(hoja, bloques, totalFilas) {
  hoja.getRange(1, 1, 1, COLUMNAS).merge().setFontSize(14).setFontWeight('bold');
  hoja.getRange(2, 1, 1, COLUMNAS).merge().setFontColor('#666666').setFontStyle('italic');

  bloques.forEach((b) => {
    const fondo = b.equipo.colorPrincipal || '#333333';
    const texto = b.equipo.colorSecundario || '#FFFFFF';

    hoja.getRange(b.fila, 1, 1, COLUMNAS).merge()
      .setBackground(fondo).setFontColor(texto).setFontWeight('bold').setFontSize(12);
    hoja.getRange(b.fila + 1, 1, 1, COLUMNAS)
      .setBackground('#EEEEEE').setFontWeight('bold').setWrap(true)
      .setHorizontalAlignment('center').setVerticalAlignment('middle');

    if (b.cantidad > 0) {
      const datos = b.fila + 2;
      hoja.getRange(datos, 3, b.cantidad, 1).setNumberFormat('0.00');
      hoja.getRange(datos, 4, b.cantidad, 1).setNumberFormat('0');
      hoja.getRange(datos, 5, b.cantidad, 3).setNumberFormat('0.0');
      hoja.getRange(datos, 8, b.cantidad, 1).setNumberFormat('0.00');
      hoja.getRange(datos, 2, b.cantidad, COLUMNAS - 1).setHorizontalAlignment('center');
      hoja.getRange(b.fila + 1, 1, b.cantidad + 1, COLUMNAS)
        .setBorder(true, true, true, true, true, true, '#CCCCCC', SpreadsheetApp.BorderStyle.SOLID);
    }
  });

  hoja.setColumnWidth(1, 220);
  hoja.setColumnWidth(2, 45);
  hoja.setColumnWidths(3, COLUMNAS - 2, 95);
  hoja.setFrozenRows(0);
  if (hoja.getMaxRows() > totalFilas + 5) {
    hoja.deleteRows(totalFilas + 6, hoja.getMaxRows() - totalFilas - 5);
  }
}

function fila_(celdas) {
  const fila = celdas.slice();
  while (fila.length < COLUMNAS) fila.push('');
  return fila;
}

function num_(v) {
  return v === null || v === undefined ? '' : v;
}
