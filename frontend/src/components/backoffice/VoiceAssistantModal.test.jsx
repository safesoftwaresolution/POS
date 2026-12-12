import React from 'react';
import { afterEach, describe, expect, it, vi } from 'vitest';
import { cleanup, fireEvent, render, screen, waitFor } from '@testing-library/react';
import VoiceAssistantModal from './VoiceAssistantModal';
import { getStoreVoiceAssistantApi, setStoreVoiceAssistantApi } from '../../services/backoffice/storesApi';

vi.mock('../../services/backoffice/storesApi', () => ({
  getStoreVoiceAssistantApi: vi.fn(), setStoreVoiceAssistantApi: vi.fn(async () => ({})),
}));

afterEach(() => {
  cleanup();
  vi.clearAllMocks();
});

describe('VoiceAssistantModal', () => {
  it('activates the assistant for the store and warns when the server has it off', async () => {
    vi.mocked(getStoreVoiceAssistantApi).mockResolvedValue({ enabled: false, serverEnabled: false });
    render(<VoiceAssistantModal store={{ id: 5, name: 'Centro' }} onClose={() => {}} />);

    fireEvent.click(await screen.findByRole('button', { name: /activar para esta tienda/i }));

    await waitFor(() => expect(setStoreVoiceAssistantApi).toHaveBeenCalledWith(5, true));
    expect(screen.getByText(/apagado en el servidor/i)).toBeTruthy();
  });
});
