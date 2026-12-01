package dev.hoyin1600p.vhaccelerator.mixin.client.network;

import dev.hoyin1600p.vhaccelerator.client.network.FastIpPingSupport;
import net.minecraft.client.multiplayer.resolver.ServerAddressResolver;
import net.minecraft.client.multiplayer.resolver.ServerNameResolver;
import net.minecraft.client.multiplayer.resolver.ServerRedirectHandler;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Wraps {@link ServerNameResolver}'s address resolver and DNS SRV redirect
 * handler so numeric IPv4/IPv6 literals resolve locally with a pre-populated
 * hostname (preventing blocking reverse-DNS PTR lookups) and skip futile
 * {@code _minecraft._tcp.<ip>} SRV queries.
 */
@Mixin(ServerNameResolver.class)
public final class ServerNameResolverFastIpMixin {
    @Shadow
    @Final
    @Mutable
    private ServerAddressResolver resolver;

    @Shadow
    @Final
    @Mutable
    private ServerRedirectHandler redirectHandler;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void vha$wrapResolverAndRedirect(CallbackInfo ci) {
        this.resolver = FastIpPingSupport.wrapResolver(this.resolver);
        this.redirectHandler = FastIpPingSupport.wrapRedirectHandler(this.redirectHandler);
    }
}
