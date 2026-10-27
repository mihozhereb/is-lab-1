import { HashRouter, Navigate, Route, Routes } from 'react-router';
import { AppLayout } from './layout/AppLayout';
import { LiveUpdatesProvider } from './live/LiveUpdates';
import { AuxiliaryPage } from './pages/AuxiliaryPage';
import {
  addressConfig,
  coordinatesConfig,
  locationConfig,
  organizationConfig,
  personConfig,
} from './pages/auxiliaryConfigs';
import { ProductsPage } from './pages/ProductsPage';
import { SpecialOperationsPage } from './pages/SpecialOperationsPage';
import { DialogsProvider } from './ui/Dialogs';
import { NotificationsProvider } from './ui/Notifications';

export function App() {
  return (
    <NotificationsProvider>
      <DialogsProvider>
        <LiveUpdatesProvider>
          <HashRouter>
            <Routes>
              <Route element={<AppLayout />}>
                <Route path="/products" element={<ProductsPage />} />
                <Route path="/special" element={<SpecialOperationsPage />} />
                <Route path="/refs/coordinates" element={<AuxiliaryPage key="coordinates" config={coordinatesConfig} />} />
                <Route
                  path="/refs/organizations"
                  element={<AuxiliaryPage key="organizations" config={organizationConfig} />}
                />
                <Route path="/refs/persons" element={<AuxiliaryPage key="persons" config={personConfig} />} />
                <Route path="/refs/addresses" element={<AuxiliaryPage key="addresses" config={addressConfig} />} />
                <Route path="/refs/locations" element={<AuxiliaryPage key="locations" config={locationConfig} />} />
              </Route>
              <Route path="*" element={<Navigate to="/products" replace />} />
            </Routes>
          </HashRouter>
        </LiveUpdatesProvider>
      </DialogsProvider>
    </NotificationsProvider>
  );
}
