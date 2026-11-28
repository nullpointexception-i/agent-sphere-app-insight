import type { ReactNode } from 'react';

/** The qiankun host controls the outer layout; the slave only renders its routes. */
export function rootContainer(container: ReactNode) {
  return container;
}
