// findBy/waitFor default to a 1s async-util timeout; slow CI runners need more
// headroom for React to commit the queried element after an async flow.
const { configure } = require('@testing-library/react');

configure({ asyncUtilTimeout: 10000 });
