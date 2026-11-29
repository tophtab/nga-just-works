# Retrofit 2.6 predates these upstream R8 full-mode metadata rules.
# Source: square/retrofit retrofit/src/main/resources/META-INF/proguard/retrofit2.pro
-keepattributes Signature, InnerClasses, EnclosingMethod

# The Rx adapter reflects generic return types such as Observable<String>.
-if interface * { @retrofit2.http.* public *** *(...); }
-keep,allowoptimization,allowshrinking,allowobfuscation class <3>

# Suspend service methods and Response<T> also expose their type arguments.
-keep,allowoptimization,allowshrinking,allowobfuscation class kotlin.coroutines.Continuation
-keep,allowoptimization,allowshrinking,allowobfuscation class retrofit2.Response
