import { Card, Layout, Space, Typography } from 'antd'

const { Content, Header } = Layout

export function DashboardPage() {
  return (
    <Layout style={{ minHeight: '100vh' }}>
      <Header style={{ display: 'flex', alignItems: 'center', background: '#fff' }}>
        <Typography.Title level={4} style={{ margin: 0 }}>
          AI Study Assistant
        </Typography.Title>
      </Header>
      <Content style={{ padding: 24 }}>
        <Space direction="vertical" size="large" style={{ width: '100%' }}>
          <Typography.Title level={2}>Trợ lý ôn thi thông minh</Typography.Title>
          <Card>
            <Typography.Paragraph style={{ marginBottom: 0 }}>
              Môi trường phát triển đã sẵn sàng. Các tính năng sẽ được triển khai theo từng module.
            </Typography.Paragraph>
          </Card>
        </Space>
      </Content>
    </Layout>
  )
}
