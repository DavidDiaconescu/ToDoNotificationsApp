// Placeholder for the Notifications micro-frontend (exposed as notifications_mfe/NotificationsApp).
// TODO: connect with @stomp/stompjs to /ws and subscribe to /topic/notifications.
export default function NotificationsApp() {
  return (
    <section style={{ border: '1px solid #059669', borderRadius: 8, padding: 16 }}>
      <h2>Notifications</h2>
      <p>Notifications MFE loaded</p>
    </section>
  )
}
