# Machine Cold-Chain Service

## PostgreSQL enum migration note

The service adds `SENSOR_ERROR` to `alerts.alert_type`; new alert acknowledgement columns are nullable. If an existing PostgreSQL database has a `CHECK` constraint restricting alert types or machine statuses, inspect its actual constraint names before upgrading. For the conventional names below, remove only the constraints that exist and prevent the new values:

```sql
ALTER TABLE alerts DROP CONSTRAINT IF EXISTS alerts_alert_type_check;
ALTER TABLE vending_machines DROP CONSTRAINT IF EXISTS vending_machines_status_check;
```

Do not run these statements blindly if your database uses differently named constraints; identify the relevant constraint first. Hibernate `ddl-auto: update` does not remove existing check constraints.
