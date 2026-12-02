# Yoim v0.2.10 – Instrumentation path

Previous version proved we can load the class + all native libs.
This version uses Instrumentation.newActivity() + callActivityOnCreate()
instead of manually calling onCreate via reflection.
