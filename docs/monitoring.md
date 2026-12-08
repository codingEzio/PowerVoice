# Monitor PowerVoice on Android

Configure an installed monitor with
`./bin/power-voice --serial DEVICE_SERIAL receiver your.package/.StatusReceiver`.
Use `receiver off` to stop sending reports.

The explicit broadcast action is `org.powervoice.STATUS_V1`. The required string
extra `state` is one of `starting`, `running`, `retrying`, `stopped` or `failed`.
The supervisor sends transitions and a `running` report about every 30 seconds
while its listener is ready. Declare an exported receiver restricted to
`android.permission.DUMP` so the Android shell can submit reports and ordinary
apps cannot. Validate the action and exact allowed states. Keep the last report
and its monotonic receipt time local, expire it after 75 seconds, and clear its
freshness after a boot change. A killed supervisor may stop sending reports.

The message describes listener liveness. Test ChatGPT Voice separately to verify
mic access, the audio route and a response from the service.

Use `power-voice --serial DEVICE_SERIAL action` to read the selected action.
For a physical-key test, compare `status.lastAction` with the phone's visible
result. `preview` runs the same dispatcher but does not update `lastAction`.
A `dispatched` receipt means Android accepted the launch request. It does not
prove the destination rendered or that a voice service replied.
