(ns anthropic.impl.sdk
  "Reflection-based conversion between idiomatic Clojure maps and SDK models."
  (:require [anthropic.core :as core]
            [clojure.string :as str])
  (:import (com.anthropic.core JsonValue ObjectMappers)
           (java.util Optional)))

(set! *warn-on-reflection* true)

(def ^:private json->clj @#'core/json->clj)

(defn keywordize [x]
  (-> x str str/lower-case (str/replace "_" "-") keyword))

(defn dynamic-call [target method & args]
  (clojure.lang.Reflector/invokeInstanceMethod target method (to-array args)))

(defn accepts-args? [^java.lang.reflect.Method m args]
  (every? (fn [[^Class t a]]
            (cond (nil? a) (not (.isPrimitive t))
                  (= t Boolean/TYPE) (boolean? a)
                  (.isPrimitive t) (number? a)
                  :else (instance? t a)))
          (map vector (.getParameterTypes m) args)))

(defn dynamic-static-call [^Class target method & args]
  (let [arity-matches (filter #(and (= method (.getName ^java.lang.reflect.Method %))
                                    (= (count args) (alength (.getParameterTypes ^java.lang.reflect.Method %))))
                              (.getMethods target))
        ^java.lang.reflect.Method m (or (first (filter #(accepts-args? % args) arity-matches))
                                        (first arity-matches))]
    (.invoke m nil (object-array args))))

(defn- kebab-keys [value]
  (cond (map? value) (into {} (map (fn [[k v]] [(-> k name (str/replace "_" "-") keyword) (kebab-keys v)])) value)
        (sequential? value) (mapv kebab-keys value)
        :else value))

(declare enum-keywords)
(defn enum-keywords [o value]
  (cond
    (instance? com.anthropic.core.Enum o) (keywordize (dynamic-call o "asString"))
    (instance? Optional o) (when (.isPresent ^Optional o) (enum-keywords (.get ^Optional o) value))
    (instance? java.util.List o) (mapv enum-keywords o value)
    (and (some? o) (map? value) (.startsWith (.getName (class o)) "com.anthropic.models."))
    (reduce (fn [m ^java.lang.reflect.Method method]
              (let [name (.getName method) key (-> name (str/replace #"([a-z])([A-Z])" "$1-$2") str/lower-case keyword)]
                (if (and (zero? (alength (.getParameterTypes method))) (contains? m key) (not (str/starts-with? name "_")))
                  (assoc m key (enum-keywords (.invoke method o (object-array 0)) (get m key))) m)))
            value (.getMethods (class o)))
    :else value))

(defn obj->clj [^Object o]
  (when (some? o) (enum-keywords o (kebab-keys (json->clj (JsonValue/from o))))))

(defn- wire [value] (-> value name str/lower-case (str/replace "-" "_")))
(defn- type-class [^java.lang.reflect.Type type]
  (cond (instance? Class type) type
        (instance? java.lang.reflect.ParameterizedType type) (let [raw (.getRawType ^java.lang.reflect.ParameterizedType type)] (when (instance? Class raw) raw))))
(defn- camel-key [k] (let [[head & tail] (str/split (name k) #"-")] (apply str head (map str/capitalize tail))))
(defn- sdk-json-data [value]
  (cond (map? value) (into {} (map (fn [[k v]] [(if (keyword? k) (wire k) (str k)) (sdk-json-data v)])) value)
        (sequential? value) (mapv sdk-json-data value)
        (keyword? value) (wire value)
        :else value))
(defn ->sdk-object [^Class target value] (.convertValue (ObjectMappers/jsonMapper) (sdk-json-data value) target))
(defn- sdk-enum [^Class target value]
  (let [wanted (keywordize (name value))
        known (for [^java.lang.reflect.Field f (.getFields target) :when (and (java.lang.reflect.Modifier/isStatic (.getModifiers f)) (= target (.getType f)))] [f (.get f nil)])]
    (or (some (fn [[^java.lang.reflect.Field f e]] (when (or (= wanted (keywordize (.getName f))) (= wanted (keywordize (str (dynamic-call e "asString"))))) e)) known)
        (dynamic-static-call target "of" (wire value)))))
(defn- dynamic-value [^Class target generic-type value]
  (cond (nil? value) nil
        (and (.isAssignableFrom com.anthropic.core.Enum target) (or (keyword? value) (string? value))) (sdk-enum target value)
        (= target String) (str value)
        (or (= target Long/TYPE) (= target Long)) (long value)
        (or (= target Integer/TYPE) (= target Integer)) (int value)
        (or (= target Boolean/TYPE) (= target Boolean)) (boolean value)
        (= target java.time.LocalDate) (if (instance? java.time.LocalDate value) value (java.time.LocalDate/parse (str value)))
        (= target java.time.OffsetDateTime) (if (instance? java.time.OffsetDateTime value) value (java.time.OffsetDateTime/parse (str value)))
        (.isAssignableFrom java.util.List target) (let [et (when (instance? java.lang.reflect.ParameterizedType generic-type) (type-class (first (.getActualTypeArguments ^java.lang.reflect.ParameterizedType generic-type))))] (mapv #(dynamic-value (or et Object) nil %) value))
        (or (keyword? value) (string? value)) (try (dynamic-static-call target "of" (if (keyword? value) (wire value) value)) (catch Throwable _ value))
        (and (map? value) (.startsWith (.getName target) "com.anthropic.models.")) (->sdk-object target value)
        :else value))
(def ^:private wrapper-param-types #{java.util.Optional com.anthropic.core.JsonField JsonValue com.anthropic.core.MultipartField})
(defn- declared-field-type [builder method-name]
  (let [built (.getReturnType (.getMethod (class builder) "build" (make-array Class 0))) getter (try (.getMethod built method-name (make-array Class 0)) (catch NoSuchMethodException _ nil))]
    (when getter (let [t (.getGenericReturnType ^java.lang.reflect.Method getter)] (if (and (instance? java.lang.reflect.ParameterizedType t) (= java.util.Optional (.getRawType ^java.lang.reflect.ParameterizedType t))) (type-class (first (.getActualTypeArguments ^java.lang.reflect.ParameterizedType t))) (type-class t))))))
(defn- builder-setter [builder method-name value]
  (let [pt (fn [^java.lang.reflect.Method m] (aget (.getParameterTypes m) 0)) candidates (filter #(and (= method-name (.getName ^java.lang.reflect.Method %)) (= 1 (alength (.getParameterTypes ^java.lang.reflect.Method %))) (not= java.util.Optional (pt %))) (.getMethods (class builder))) plain (remove #(contains? wrapper-param-types (pt %)) candidates) declared (when (next plain) (declared-field-type builder method-name))]
    (or (first (filter #(instance? (pt %) value) plain))
        ;; Generated union fields commonly also expose a String shorthand. A
        ;; keyword is idiomatic Clojure input for that shorthand, not a union.
        (when (keyword? value) (first (filter #(= String (pt %)) plain)))
        (first (filter #(= declared (pt %)) plain)) (first plain) (first candidates))))
(defn ->dynamic-params [class-or-name opts]
  (let [^Class param-class (if (instance? Class class-or-name) class-or-name (Class/forName class-or-name)) builder (dynamic-static-call param-class "builder")]
    (doseq [[key value] opts :when (some? value)]
      (let [^java.lang.reflect.Method method (builder-setter builder (camel-key key) value)]
        (when-not method (throw (ex-info (str "Unknown option " key " for " (.getName param-class)) {:anthropic/error :invalid-option :key key})))
        (try (.invoke method builder (object-array [(dynamic-value (aget (.getParameterTypes method) 0) (aget (.getGenericParameterTypes method) 0) value)]))
             (catch java.lang.reflect.InvocationTargetException e (throw (or (.getCause e) e))))))
    (dynamic-call builder "build")))
