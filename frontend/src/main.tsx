import '@fontsource/be-vietnam-pro/vietnamese-400';
import '@fontsource/be-vietnam-pro/vietnamese-600';
import '@fontsource/be-vietnam-pro/latin-400';
import '@fontsource/be-vietnam-pro/latin-600';
import '@fontsource/big-shoulders-display/vietnamese-800';
import '@fontsource/big-shoulders-display/latin-800';
import './styles.css';
import { StrictMode } from 'react';
import { createRoot } from 'react-dom/client';
import { App } from './App';

createRoot(document.getElementById('root')!).render(
  <StrictMode>
    <App />
  </StrictMode>,
);
