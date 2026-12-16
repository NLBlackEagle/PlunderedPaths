package plunderedpaths.proxy;

public class ClientProxy extends CommonProxy {

    @Override
    public void preInit() {
        plunderedpaths.client.CompassKeys.register();
    }
}
