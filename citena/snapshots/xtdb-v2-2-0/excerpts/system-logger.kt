val KClass<*>.logger: Logger get() = System.getLogger(qualifiedName)
