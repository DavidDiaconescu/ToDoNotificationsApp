// Type declarations for the federated remote modules (see types.ts for the props contract).
declare module 'tasks_mfe/TasksApp' {
  const TasksApp: import('react').ComponentType<import('./types.ts').RemoteProps>
  export default TasksApp
}
declare module 'notifications_mfe/NotificationsApp' {
  const NotificationsApp: import('react').ComponentType<import('./types.ts').RemoteProps>
  export default NotificationsApp
}
