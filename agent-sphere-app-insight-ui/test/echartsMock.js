// Lightweight ECharts stub for jsdom suites. Chart pixels are not asserted;
// the real library is ESM and is not transformed by the jest TS pipeline.
const instance = () => ({
  setOption() {},
  on() {},
  off() {},
  resize() {},
  dispose() {},
  getOption() {
    return {};
  },
});
const component = {};
module.exports = {
  use() {},
  init: instance,
  PieChart: component,
  BarChart: component,
  LineChart: component,
  HeatmapChart: component,
  GridComponent: component,
  LegendComponent: component,
  TooltipComponent: component,
  MarkLineComponent: component,
  VisualMapComponent: component,
  CanvasRenderer: component,
};
