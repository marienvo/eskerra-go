# AndroidX Test uses these compile-time annotations. The Android runner does not need them.
-dontwarn com.google.errorprone.annotations.CanIgnoreReturnValue
-dontwarn com.google.errorprone.annotations.MustBeClosed

-keep class com.eskerra.go.data.search.VaultSearchParityProbe { *; }
-keep class com.eskerra.go.data.search.SearchParityNative { native <methods>; }
