import React from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen } from '@testing-library/react';
import DateRangeFilter from './DateRangeFilter';
import { isoDaysAgo } from '../../utils/format';

describe('DateRangeFilter', () => {
  afterEach(cleanup);

  it('offers "Ayer" only when asked for', () => {
    const onChange = vi.fn();
    const today = isoDaysAgo(0);
    const { rerender } = render(<DateRangeFilter from={today} to={today} onChange={onChange} />);
    expect(screen.queryByRole('button', { name: 'Ayer' })).toBeNull();

    rerender(<DateRangeFilter from={today} to={today} onChange={onChange} withYesterday />);
    fireEvent.click(screen.getByRole('button', { name: 'Ayer' }));
    expect(onChange).toHaveBeenCalledWith(isoDaysAgo(1), isoDaysAgo(1));
  });
});
