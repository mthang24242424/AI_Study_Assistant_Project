import { Result } from 'antd'
import { Route, Routes } from 'react-router-dom'
import { DashboardPage } from '../../pages/dashboard/DashboardPage'

export function AppRoutes() {
  return (
    <Routes>
      <Route path="/" element={<DashboardPage />} />
      <Route
        path="*"
        element={<Result status="404" title="404" subTitle="Không tìm thấy trang." />}
      />
    </Routes>
  )
}
