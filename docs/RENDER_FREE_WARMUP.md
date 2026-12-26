# BITTU API free-tier daytime warm-up

This workflow sends a lightweight `GET https://bittu-ai.onrender.com/health`
request every 10 minutes from approximately **06:33 to 23:23 India time**.
It does not call an AI model, use an API key, or change Render settings.

## Why the schedule is limited

Render Free web services can spin down after 15 minutes without inbound traffic.
A request every 10 minutes can keep this API awake during the scheduled window,
but it is not an uptime guarantee: GitHub may delay scheduled jobs, and Render
may restart a Free instance at any time.

The Render workspace has a shared allowance of 750 Free instance hours per
calendar month. A 24-hour warm-up would use about 720-744 hours for this one
service alone, leaving almost nothing for the other Free web services in the
same workspace. The daytime schedule is intended to use roughly 510-530 hours
per 30/31-day month, leaving some allowance for those services. Actual usage
must be checked in Render's Monthly Included Usage dashboard.

## Important limits

- Outside the scheduled window, Render may spin the API down after 15 minutes.
- If GitHub delays a scheduled run by more than 15 minutes, a cold start may
  still happen. The workflow retries the health request while the API wakes.
- Render can restart Free services independently of idle spin-down.
- If the workspace reaches 750 instance hours, Render can suspend its Free web
  services until the next calendar month.
- The separate HAPI project is not changed by this workflow.

## Control

The schedule can be disabled from the GitHub Actions page by disabling
**BITTU API daytime warm-up**. A manual run is available through
**Run workflow**. No repository or Render secrets are required.
