/*
 * Drishti Elements
 *
 * Copyright (c) 2026 Ashutosh Sinha <ajsinha@gmail.com>.
 * All rights reserved.
 *
 * PROPRIETARY.
 *
 * This file is the proprietary property of Ashutosh Sinha.
 * Copying, use, modification or distribution of this file, via any medium,
 * is not permitted except with the express prior written permission of the
 * copyright holder.
 *
 * See the LICENSE file in the root of this repository.
 */
/* The gallery's map pages (made-up figures): a view's map panels drawn out of the box by drishti-views with drishti-chart's geo part
   (the world shaded by country, the United States by state, Canada by province), and the map helper itself drawing a bubbles layer. */
(function (root) {
  'use strict';
  const NS = (root.Drishti = root.Drishti || {});
  const GAL = (NS.gallery = NS.gallery || {});
  const demos = (GAL.demos = GAL.demos || []);
  const items = (pairs) => pairs.map((p) => ({ code: p[0], value: p[1], text: p[1].toLocaleString('en-US') }));
  const WORLD = { mode: 'world', highlight: 'GBR', unit: 'USD m',
    shade: { label: 'Exposure', items: items([['USA', 4200], ['CAN', 1800], ['GBR', 1500], ['DEU', 1300], ['FRA', 950], ['JPN', 880], ['CHE', 640], ['IND', 600], ['BRA', 410], ['AUS', 370], ['SGP', 220], ['ZAF', 140], ['MEX', 120]]) },
    link: { kind: 'country', template: 'country/{iso3}', codes: ['USA', 'GBR', 'DEU', 'FRA', 'JPN'] } };
  const US = { mode: 'region', region: 'USA', shade: { label: 'Orders', items: items([['US-CA', 910], ['US-TX', 720], ['US-NY', 650], ['US-FL', 400], ['US-IL', 380], ['US-WA', 260], ['US-MA', 240], ['US-GA', 200], ['US-AK', 40], ['US-HI', 35]]) } };
  const CA = { mode: 'region', region: 'CAN', shade: { label: 'Orders', items: items([['CA-ON', 500], ['CA-QC', 350], ['CA-BC', 300], ['CA-AB', 220], ['CA-MB', 60], ['CA-NS', 45]]) } };
  const HUBS = { mode: 'world', unit: 'USD bn', shade: WORLD.shade,                          // contract 1.1: points drawn as bubbles
    points: [['New York', 40.71, -74.01, 610], ['London', 51.51, -0.13, 420], ['Tokyo', 35.68, 139.69, 230], ['Hong Kong', 22.32, 114.17, 210], ['Singapore', 1.35, 103.82, 180],
      ['Frankfurt', 50.11, 8.68, 120], ['Zurich', 47.37, 8.54, 95], ['Toronto', 43.65, -79.38, 80], ['Sydney', -33.87, 151.21, 60], ['Sao Paulo', -23.55, -46.63, 45], ['Mumbai', 19.08, 72.88, 40]]
      .map((x) => ({ label: x[0], lat: x[1], lon: x[2], value: x[3], text: x[3] + ' bn', link: { kind: 'hub', id: x[0], mnemonic: null } })) };
  const view = (which) => ({
    contract: which === 'hubs' ? '1.1' : '1.0', ref: { kind: 'book', id: 'GLOBAL-1' }, title: { pill: 'Book · Exposure', id: 'GLOBAL-1' },
    panels: (which === 'all' ? ['world', 'us', 'ca'] : [which]).map((id) => ({ id: id, kind: 'map', inferred: false, empty: false,
      title: { world: 'Exposure by country', us: 'Orders by state', ca: 'Orders by province', hubs: 'Trading hubs, sized by daily volume' }[id], data: { world: WORLD, us: US, ca: CA, hubs: HUBS }[id] })),
    keys: [{ key: 'F9', label: 'Raw JSON', action: 'raw' }] });

  ['world', 'us', 'ca', 'hubs'].forEach((which) => {
    GAL.dataset('map-view-' + which, { as: which + 'MapView', words: 'a map panel ViewModel (' + which + '), made-up figures (your server\'s view)', make: () => view(which) });
  });
  const mapEx = (id, title, words, which) => ({ id, title, words, height: 480, element: { tag: 'elements-view', attrs: { density: 'compact', label: title }, props: { viewModel: { $data: 'map-view-' + which } } } });

  demos.push({ id: 'view-maps', library: 'drishti-views-kinds', title: 'Maps in a view', about: 'drishti_views-charts.js', types: ['PaintOptions'], events: ['link', 'key'], keys: [],
    summary: 'A map panel draws out of the box: the geo part and the vendored public-domain shapes load the first time a view has a map. The world by country, or a country by its states or provinces; a click on a place opens its link.',
    examples: [mapEx('view-map-world', 'The world', 'shade lists a value per country code.', 'world'), mapEx('view-map-us', 'The United States by state', 'mode: "region" with the country code.', 'us'),
      mapEx('view-map-canada', 'Canada by province', 'The same for provinces and territories.', 'ca'), mapEx('view-map-hubs', 'Points as bubbles', 'points give a longitude, latitude and value.', 'hubs')] });

  const BUBBLES = {
    world: [{ lon: -74.0, lat: 40.7, value: 420, name: 'New York' }, { lon: -0.1, lat: 51.5, value: 300, name: 'London' }, { lon: 139.7, lat: 35.7, value: 180, name: 'Tokyo' },
      { lon: 103.8, lat: 1.35, value: 120, name: 'Singapore' }, { lon: 8.7, lat: 50.1, value: 90, name: 'Frankfurt' }, { lon: -79.4, lat: 43.7, value: 80, name: 'Toronto' }, { lon: 151.2, lat: -33.9, value: 40, name: 'Sydney' }],
    us: [{ lon: -74.0, lat: 40.7, value: 650, name: 'New York' }, { lon: -87.6, lat: 41.9, value: 380, name: 'Chicago' }, { lon: -118.2, lat: 34.1, value: 300, name: 'Los Angeles' },
      { lon: -95.4, lat: 29.8, value: 210, name: 'Houston' }, { lon: -122.3, lat: 47.6, value: 150, name: 'Seattle' }, { lon: -149.9, lat: 61.2, value: 40, name: 'Anchorage' }, { lon: -157.9, lat: 21.3, value: 30, name: 'Honolulu' }]
  };

  GAL.dataset('map-bubbles', { as: 'places', words: 'places with a longitude, latitude and value, made up (your places)', make: () => BUBBLES });

  const geoEx = (id, title, words, level, unit) => ({ id, title, words, height: 420, data: ['map-bubbles'], component: 'drishti-maps#geoHelper', options: { level, unit },
    create: function (host, data, options) {
      const core = Drishti.elements.kernel;
      const box = host.appendChild(document.createElement('div'));
      box.setAttribute('role', 'img');
      box.setAttribute('aria-label', 'Places on a map, sized by value');
      box.style.height = '400px';
      let chart = null;
      let gone = false;
      const ready = core.load(['drishti-maps', 'drishti-chart-core', 'drishti-chart-panels']).then(() => {
        const geo = Drishti.elements.maps.geoHelper({ base: core.staticUrl('vendor/echarts/maps/') });
        return (options.level === 'us' ? geo.region('USA') : geo.world()).then((shapes) => {
          if (gone) { return; }
          chart = window.echarts.init(box, null, { renderer: 'svg' });
          chart.setOption(geo.option({ level: options.level === 'us' ? 'region' : 'world', geo: shapes, t: Drishti.elements.chart_panels.panelTokens(box),
            bubbles: data.places[options.level], unit: options.unit, width: box.clientWidth || 800, height: 400 }));
        });
      });
      return { ready, destroy: () => { gone = true; if (chart) { chart.dispose(); } box.remove(); } };
    } });

  demos.push({ id: 'geo-helper', library: 'drishti-maps', title: 'The map helper: bubbles', about: 'drishti_geohelper.js', types: ['GeoMapConfig'], events: [], keys: [],
    summary: 'The maps library loads the world and every country\'s first-level regions from vendored shapes, looks places up by ISO code or name, and builds an ECharts option: a choropleth and a layer of bubbles.',
    examples: [geoEx('map-bubbles-world', 'Financial centres', 'geoHelper().world() gives the shapes.', 'world', 'trades'), geoEx('map-bubbles-us', 'Offices by state', 'geoHelper().region("USA") gives the states.', 'us', 'people')] });
}(typeof window !== 'undefined' ? window : null));
