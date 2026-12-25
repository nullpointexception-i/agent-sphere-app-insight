module.exports = {
  testEnvironment: 'node',
  // Full-page jsdom suites contend for CPU during style and accessibility queries.
  // Keep parallelism bounded by default; the CLI can still override --maxWorkers.
  maxWorkers: 2,
  // Full-page jsdom suites render antd tables and charts synchronously; on a
  // 2-core CI runner a single test can exceed the 5s default while still passing.
  testTimeout: 60000,
  setupFilesAfterEnv: ['<rootDir>/test/cleanupStyles.js', '<rootDir>/test/testingLibrary.js'],
  moduleNameMapper: {
    '^echarts(/.*)?$': '<rootDir>/test/echartsMock.js',
    '\\.module\\.less$': '<rootDir>/test/styleMock.js',
    '\\.module\\.css$': '<rootDir>/test/styleMock.js',
    '^@/(.*)$': '<rootDir>/src/$1',
  },
  transform: { '^.+\\.tsx?$': '<rootDir>/test/typescriptTransform.js' },
  passWithNoTests: true,
};
