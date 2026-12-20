module.exports = {
  testEnvironment: 'node',
  // Full-page jsdom suites contend for CPU during style and accessibility queries.
  // Keep parallelism bounded by default; the CLI can still override --maxWorkers.
  maxWorkers: 2,
  setupFilesAfterEnv: ['<rootDir>/test/cleanupStyles.js'],
  moduleNameMapper: {
    '\\.module\\.less$': '<rootDir>/test/styleMock.js',
    '^@/(.*)$': '<rootDir>/src/$1',
  },
  transform: { '^.+\\.tsx?$': '<rootDir>/test/typescriptTransform.js' },
  passWithNoTests: true,
};
